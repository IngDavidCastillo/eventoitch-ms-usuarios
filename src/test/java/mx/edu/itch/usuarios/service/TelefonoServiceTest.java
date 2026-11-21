package mx.edu.itch.usuarios.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import mx.edu.itch.usuarios.client.AndroidSmsClient;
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

/** Demo de SMS (contrato, seccion 7): solo el dueno, limite de codigos, telefonoVerificado y los dos proveedores. */
@ExtendWith(MockitoExtension.class)
class TelefonoServiceTest {

    static final UsuarioAutenticado ANA = new UsuarioAutenticado(15L, "20520123", "ESTUDIANTE");
    static final Instant AHORA = Instant.parse("2026-11-21T18:00:00Z");

    @Mock
    UsuarioRepository usuarioRepository;
    @Mock
    SmsClient twilio;
    @Mock
    AndroidSmsClient android;

    Usuario ana;

    @BeforeEach
    void preparar() {
        ana = new Usuario();
        ana.setId(15L);
        ana.setTelefono("747 123 4567");
        lenient().when(usuarioRepository.findById(15L)).thenReturn(Optional.of(ana));
        lenient().when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(android.isConfigurado()).thenReturn(true);
    }

    private TelefonoService servicio(String proveedor, Instant ahora) {
        return new TelefonoService(usuarioRepository, new UsuarioMapper(), twilio, android, new Limitador(), true,
                proveedor, Clock.fixed(ahora, ZoneId.of("America/Mexico_City")));
    }

    /** Pide un codigo por Android y regresa el que se mando en el SMS. */
    private String codigoDelSms(TelefonoService service) {
        service.enviarCodigo(15L, ANA);
        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        verify(android).enviar(eq("+527471234567"), texto.capture());
        return texto.getValue().replaceAll("\\D", "").substring(0, 6);
    }

    // ---------- Android (por defecto) ----------

    @Test
    void androidMandaUnCodigoPropioYLoGuardaCifrado() {
        String codigo = codigoDelSms(servicio("android", AHORA));

        assertThat(codigo).matches("\\d{6}");
        assertThat(ana.getTelefonoCodigoHash()).startsWith("$2").doesNotContain(codigo);
        verify(twilio, never()).enviarCodigo(anyString());
    }

    @Test
    void androidConElCodigoCorrectoQuedaVerificado() {
        TelefonoService service = servicio("android", AHORA);
        String codigo = codigoDelSms(service);

        var r = service.verificar(15L, codigo, ANA);

        assertThat(r.isTelefonoVerificado()).isTrue();
        assertThat(ana.getTelefonoCodigoHash()).isNull(); // ya no sirve otra vez
    }

    @Test
    void androidUnCodigoMaloDiceCuantosIntentosQuedan() {
        TelefonoService service = servicio("android", AHORA);
        String codigo = codigoDelSms(service);
        String malo = codigo.equals("000000") ? "111111" : "000000";

        assertThatThrownBy(() -> service.verificar(15L, malo, ANA))
                .isInstanceOf(ValidacionException.class)
                .hasMessage("Codigo incorrecto, te quedan 4 intentos");
        assertThat(ana.isTelefonoVerificado()).isFalse();
    }

    @Test
    void androidElCodigoVenceALos10Minutos() {
        String codigo = codigoDelSms(servicio("android", AHORA));

        assertThatThrownBy(() -> servicio("android", AHORA.plusSeconds(10 * 60 + 1)).verificar(15L, codigo, ANA))
                .isInstanceOf(ValidacionException.class)
                .hasMessageContaining("vencio");
    }

    @Test
    void androidSinUsuarioYContrasenaResponde503() {
        when(android.isConfigurado()).thenReturn(false);

        assertThatThrownBy(() -> servicio("android", AHORA).enviarCodigo(15L, ANA))
                .isInstanceOf(ServicioNoDisponibleException.class)
                .hasMessageContaining("ANDROID_SMS_USUARIO");
    }

    // ---------- Twilio ----------

    @Test
    void twilioMandaElCodigoAlTelefonoConMas52() {
        servicio("twilio", AHORA).enviarCodigo(15L, ANA);

        verify(twilio).enviarCodigo("+527471234567");
        verify(android, never()).enviar(anyString(), anyString());
    }

    @Test
    void twilioConElCodigoCorrectoQuedaVerificado() {
        when(twilio.verificarCodigo("+527471234567", "123456")).thenReturn(true);

        assertThat(servicio("twilio", AHORA).verificar(15L, "123456", ANA).isTelefonoVerificado()).isTrue();
    }

    // ---------- Reglas comunes ----------

    @Test
    void noSePuedePedirOtroAntesDe60Segundos() {
        TelefonoService service = servicio("android", AHORA);
        service.enviarCodigo(15L, ANA);

        assertThatThrownBy(() -> service.enviarCodigo(15L, ANA))
                .isInstanceOf(DemasiadasPeticionesException.class)
                .hasMessageContaining("Espera");
    }

    @Test
    void soloElDuenoDelPerfil() {
        UsuarioAutenticado otro = new UsuarioAutenticado(20L, "20520999", "ADMINISTRADOR");

        assertThatThrownBy(() -> servicio("android", AHORA).enviarCodigo(15L, otro))
                .isInstanceOf(SinPermisoException.class);
    }

    @Test
    void sinTelefonoResponde400() {
        ana.setTelefono(null);

        assertThatThrownBy(() -> servicio("android", AHORA).enviarCodigo(15L, ANA))
                .isInstanceOf(ValidacionException.class)
                .hasMessageContaining("agrega tu telefono");
    }

    @Test
    void conSmsApagadoResponde503() {
        TelefonoService apagado = new TelefonoService(usuarioRepository, new UsuarioMapper(), twilio, android,
                new Limitador(), false, "android", Clock.systemUTC());

        assertThatThrownBy(() -> apagado.enviarCodigo(15L, ANA))
                .isInstanceOf(ServicioNoDisponibleException.class)
                .hasMessage("La verificacion por SMS no esta activa");
    }

    @Test
    void formatoDelTelefono() {
        assertThat(TelefonoService.formatoTwilio("7471234567")).isEqualTo("+527471234567");
        assertThat(TelefonoService.formatoTwilio("+52 747 123 4567")).isEqualTo("+527471234567");
        assertThatThrownBy(() -> TelefonoService.formatoTwilio("12345")).isInstanceOf(ValidacionException.class);
    }
}
