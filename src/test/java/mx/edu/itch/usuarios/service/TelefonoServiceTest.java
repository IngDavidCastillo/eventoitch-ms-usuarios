package mx.edu.itch.usuarios.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import mx.edu.itch.usuarios.client.SmsClient;
import mx.edu.itch.usuarios.config.Limitador;
import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.exception.DemasiadasPeticionesException;
import mx.edu.itch.usuarios.exception.ServicioNoDisponibleException;
import mx.edu.itch.usuarios.exception.SinPermisoException;
import mx.edu.itch.usuarios.exception.ValidacionException;
import mx.edu.itch.usuarios.mapper.UsuarioMapper;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/** Demo de SMS (contrato, seccion 7): solo el dueno, limite de codigos y telefonoVerificado. */
@ExtendWith(MockitoExtension.class)
class TelefonoServiceTest {

    static final UsuarioAutenticado ANA = new UsuarioAutenticado(15L, "20520123", "ESTUDIANTE");

    @Mock
    UsuarioRepository usuarioRepository;
    @Mock
    SmsClient smsClient;

    TelefonoService service;
    Usuario ana;

    @BeforeEach
    void preparar() {
        service = new TelefonoService(usuarioRepository, new UsuarioMapper(), smsClient, new Limitador());
        ana = new Usuario();
        ana.setId(15L);
        ana.setTelefono("747 123 4567");
        lenient().when(usuarioRepository.findById(15L)).thenReturn(Optional.of(ana));
        lenient().when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void mandaElCodigoAlTelefonoConMas52() {
        service.enviarCodigo(15L, ANA);

        verify(smsClient).enviarCodigo("+527471234567");
    }

    @Test
    void noSePuedePedirOtroAntesDe60Segundos() {
        service.enviarCodigo(15L, ANA);

        assertThatThrownBy(() -> service.enviarCodigo(15L, ANA))
                .isInstanceOf(DemasiadasPeticionesException.class)
                .hasMessageContaining("Espera");
    }

    @Test
    void soloElDuenoDelPerfil() {
        UsuarioAutenticado otro = new UsuarioAutenticado(20L, "20520999", "ADMINISTRADOR");

        assertThatThrownBy(() -> service.enviarCodigo(15L, otro)).isInstanceOf(SinPermisoException.class);
        verify(smsClient, never()).enviarCodigo(anyString());
    }

    @Test
    void sinTelefonoResponde400() {
        ana.setTelefono(null);

        assertThatThrownBy(() -> service.enviarCodigo(15L, ANA))
                .isInstanceOf(ValidacionException.class)
                .hasMessageContaining("agrega tu telefono");
    }

    @Test
    void conSmsApagadoResponde503() {
        doThrow(new ServicioNoDisponibleException(SmsClient.APAGADO)).when(smsClient).revisarActivo();

        assertThatThrownBy(() -> service.enviarCodigo(15L, ANA))
                .isInstanceOf(ServicioNoDisponibleException.class)
                .hasMessage("La verificacion por SMS no esta activa");
    }

    @Test
    void conElCodigoCorrectoQuedaVerificado() {
        when(smsClient.verificarCodigo("+527471234567", "123456")).thenReturn(true);

        var r = service.verificar(15L, "123456", ANA);

        assertThat(r.isTelefonoVerificado()).isTrue();
        assertThat(ana.isTelefonoVerificado()).isTrue();
    }

    @Test
    void conUnCodigoMaloNoSeMarca() {
        when(smsClient.verificarCodigo("+527471234567", "000000")).thenReturn(false);

        assertThatThrownBy(() -> service.verificar(15L, "000000", ANA)).isInstanceOf(ValidacionException.class);
        assertThat(ana.isTelefonoVerificado()).isFalse();
    }

    @Test
    void formatoDelTelefono() {
        assertThat(TelefonoService.formatoTwilio("7471234567")).isEqualTo("+527471234567");
        assertThat(TelefonoService.formatoTwilio("+52 747 123 4567")).isEqualTo("+527471234567");
        assertThatThrownBy(() -> TelefonoService.formatoTwilio("12345")).isInstanceOf(ValidacionException.class);
    }
}
