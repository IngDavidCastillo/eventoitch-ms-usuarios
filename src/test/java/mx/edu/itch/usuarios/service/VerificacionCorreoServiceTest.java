package mx.edu.itch.usuarios.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import mx.edu.itch.usuarios.client.CodigoCorreoEvent;
import mx.edu.itch.usuarios.config.Limitador;
import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.entity.EstadoUsuario;
import mx.edu.itch.usuarios.entity.TipoUsuario;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.exception.ConflictoException;
import mx.edu.itch.usuarios.exception.DemasiadasPeticionesException;
import mx.edu.itch.usuarios.exception.SinPermisoException;
import mx.edu.itch.usuarios.exception.ValidacionException;
import mx.edu.itch.usuarios.mapper.UsuarioMapper;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/**
 * Verificacion del correo con codigo de 6 digitos (contrato, seccion 7). Sin base de datos (Mockito) y con un
 * reloj fijo para probar vencimientos y esperas.
 */
@ExtendWith(MockitoExtension.class)
class VerificacionCorreoServiceTest {

    static final ZoneId MEXICO = ZoneId.of("America/Mexico_City");
    static final Instant AHORA = Instant.parse("2026-11-21T18:00:00Z");

    @Mock
    UsuarioRepository usuarioRepository;
    @Mock
    ApplicationEventPublisher eventos;

    VerificacionCorreoService service;
    Usuario ana;

    @BeforeEach
    void preparar() {
        service = nuevoServicio(AHORA);
        ana = new Usuario();
        ana.setId(15L);
        ana.setNombre("Ana");
        ana.setApellidos("Torres Bello");
        ana.setEmail("ana@ejemplo.test");
        ana.setNumeroControl("20520123");
        ana.setTipoUsuario(TipoUsuario.ESTUDIANTE);
        ana.setEstado(EstadoUsuario.ACTIVO);
        lenient().when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(usuarioRepository.findByNumeroControl("20520123")).thenReturn(Optional.of(ana));
        lenient().when(usuarioRepository.findById(15L)).thenReturn(Optional.of(ana));
    }

    private VerificacionCorreoService nuevoServicio(Instant ahora) {
        return new VerificacionCorreoService(usuarioRepository, new UsuarioMapper(), eventos, new Limitador(), 15,
                Clock.fixed(ahora, MEXICO));
    }

    /** Deja a Ana sin verificar con un codigo nuevo y lo regresa (como al registrarse). */
    private String codigoNuevo() {
        return service.prepararCodigo(ana);
    }

    // ---------- Verificar ----------

    @Test
    void elCodigoEsDeSeisDigitosYNoSeGuardaTalCual() {
        String codigo = codigoNuevo();

        assertThat(codigo).matches("[0-9]{6}");
        assertThat(ana.isEmailVerificado()).isFalse();
        assertThat(ana.getVerificacionHash()).isNotEqualTo(codigo).startsWith("$2"); // BCrypt
        assertThat(ana.getVerificacionExpira()).isEqualTo(LocalDateTime.ofInstant(AHORA, MEXICO).plusMinutes(15));
    }

    @Test
    void conElCodigoCorrectoQuedaVerificado() {
        String codigo = codigoNuevo();

        service.verificar("20520123", codigo);

        assertThat(ana.isEmailVerificado()).isTrue();
        assertThat(ana.getVerificacionHash()).isNull();
    }

    @Test
    void tambienSeVerificaConElEmailComoUsuario() {
        String codigo = codigoNuevo();
        when(usuarioRepository.findByEmail("ana@ejemplo.test")).thenReturn(Optional.of(ana));

        service.verificar("  ANA@ejemplo.test ", codigo);

        assertThat(ana.isEmailVerificado()).isTrue();
    }

    @Test
    void unCodigoIncorrectoDiceCuantosIntentosQuedan() {
        codigoNuevo();

        String malo = otro();
        assertThatThrownBy(() -> service.verificar("20520123", malo))
                .isInstanceOf(ValidacionException.class)
                .hasMessage("Codigo incorrecto, te quedan 4 intentos");
        assertThat(ana.getVerificacionIntentos()).isEqualTo(1);
        assertThat(ana.isEmailVerificado()).isFalse();
    }

    /** Un codigo que seguro no es el de Ana. */
    private String otro() {
        for (int i = 0; i < 1_000_000; i++) {
            String intento = String.format("%06d", i);
            if (!new BCryptPasswordEncoder().matches(intento, ana.getVerificacionHash())) {
                return intento;
            }
        }
        throw new IllegalStateException();
    }

    @Test
    void despuesDeCincoIntentosNiElCodigoCorrectoSirve() {
        String codigo = codigoNuevo();
        String malo = otro();
        for (int i = 0; i < VerificacionCorreoService.INTENTOS; i++) {
            assertThatThrownBy(() -> service.verificar("20520123", malo)).isInstanceOf(ValidacionException.class);
        }

        assertThatThrownBy(() -> service.verificar("20520123", codigo))
                .isInstanceOf(ValidacionException.class)
                .hasMessage(VerificacionCorreoService.CODIGO_INVALIDO);
        assertThat(ana.isEmailVerificado()).isFalse();
    }

    @Test
    void unCodigoVencidoNoSirve() {
        String codigo = codigoNuevo();
        service = nuevoServicio(AHORA.plusSeconds(16 * 60));

        assertThatThrownBy(() -> service.verificar("20520123", codigo))
                .isInstanceOf(ValidacionException.class)
                .hasMessage(VerificacionCorreoService.CODIGO_INVALIDO);
    }

    @Test
    void unaCuentaQueNoExisteRespondeIgualQueUnCodigoVencido() {
        when(usuarioRepository.findByNumeroControl("99999999")).thenReturn(Optional.empty());
        when(usuarioRepository.findByRfc("99999999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.verificar("99999999", "123456"))
                .isInstanceOf(ValidacionException.class)
                .hasMessage(VerificacionCorreoService.CODIGO_INVALIDO);
    }

    @Test
    void siYaEstabaVerificadoNoEsError() {
        ana.setEmailVerificado(true);

        service.verificar("20520123", "123456");

        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    // ---------- Reenviar ----------

    @Test
    void reenviarAntesDeUnMinutoEs429() {
        codigoNuevo(); // se acaba de mandar uno
        UsuarioAutenticado duena = new UsuarioAutenticado(15L, "20520123", "ESTUDIANTE");

        assertThatThrownBy(() -> service.reenviar(15L, duena))
                .isInstanceOf(DemasiadasPeticionesException.class)
                .hasMessageContaining("60 segundos");
    }

    @Test
    void reenviarDespuesDeUnMinutoMandaOtroCodigoQueInvalidaElAnterior() {
        String anterior = codigoNuevo();
        ana.setVerificacionEnviada(LocalDateTime.ofInstant(AHORA, ZoneOffset.of("-06:00")).minusMinutes(2));

        service.reenviar(15L, new UsuarioAutenticado(15L, "20520123", "ESTUDIANTE"));

        ArgumentCaptor<CodigoCorreoEvent> evento = ArgumentCaptor.forClass(CodigoCorreoEvent.class);
        verify(eventos).publishEvent(evento.capture());
        assertThat(evento.getValue().email()).isEqualTo("ana@ejemplo.test");
        assertThat(evento.getValue().bienvenida()).isFalse();
        // El hash guardado ahora es el del codigo nuevo
        assertThat(new BCryptPasswordEncoder().matches(evento.getValue().codigo(), ana.getVerificacionHash())).isTrue();
        if (!anterior.equals(evento.getValue().codigo())) {
            assertThat(new BCryptPasswordEncoder().matches(anterior, ana.getVerificacionHash())).isFalse();
        }
    }

    @Test
    void nadieMasPuedePedirElCodigoDeOtraCuenta() {
        codigoNuevo();
        UsuarioAutenticado otraPersona = new UsuarioAutenticado(20L, "20520999", "ESTUDIANTE");

        assertThatThrownBy(() -> service.reenviar(15L, otraPersona)).isInstanceOf(SinPermisoException.class);
    }

    @Test
    void reenviarAUnaCuentaVerificadaEs409() {
        UsuarioAutenticado admin = new UsuarioAutenticado(1L, "ADMIN", "ADMINISTRADOR");

        assertThatThrownBy(() -> service.reenviar(15L, admin)).isInstanceOf(ConflictoException.class);
    }

    @Test
    void elReenvioPublicoNoRevelaNada() {
        when(usuarioRepository.findByNumeroControl("99999999")).thenReturn(Optional.empty());
        when(usuarioRepository.findByRfc("99999999")).thenReturn(Optional.empty());
        codigoNuevo(); // Ana pidio uno hace un momento

        service.reenviarPublico("99999999"); // no existe: no truena
        service.reenviarPublico("20520123"); // pidio hace menos de 60 s: no truena, solo no manda

        verify(eventos, never()).publishEvent(any());
    }

    // ---------- Marcar a mano ----------

    @Test
    void elAdministradorPuedeMarcarloComoVerificado() {
        codigoNuevo();

        assertThat(service.marcarVerificado(15L).isEmailVerificado()).isTrue();
        assertThat(ana.getVerificacionHash()).isNull();
    }
}
