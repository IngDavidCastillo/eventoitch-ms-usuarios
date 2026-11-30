package mx.edu.itch.usuarios.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import mx.edu.itch.usuarios.client.AlertaUsuarioEvent;
import mx.edu.itch.usuarios.client.CodigoCorreoEvent;
import mx.edu.itch.usuarios.client.UsuarioCreadoEvent;
import mx.edu.itch.usuarios.client.NotificacionClient;
import mx.edu.itch.usuarios.config.Limitador;
import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.dto.UsuarioRequestDTO;
import mx.edu.itch.usuarios.dto.UsuarioResponseDTO;
import mx.edu.itch.usuarios.entity.EstadoUsuario;
import mx.edu.itch.usuarios.entity.TipoUsuario;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.exception.ConflictoException;
import mx.edu.itch.usuarios.exception.SinPermisoException;
import mx.edu.itch.usuarios.exception.DosPasosRequeridoException;
import mx.edu.itch.usuarios.exception.ValidacionException;
import mx.edu.itch.usuarios.mapper.UsuarioMapper;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/**
 * Reglas de negocio de ms-usuarios (contrato, seccion 7).
 * Prueba unitaria: sin base de datos ni otros microservicios (todo con Mockito).
 */
@ExtendWith(MockitoExtension.class)
class UsuarioServiceTest {

    static final UsuarioAutenticado ADMIN = new UsuarioAutenticado(5L, "ADMIN", "ADMINISTRADOR");
    static final UsuarioAutenticado SUPER = new UsuarioAutenticado(5L, "ADMIN", "ADMINISTRADOR", false, true);
    static final UsuarioAutenticado ANA = new UsuarioAutenticado(15L, "20520123", "ESTUDIANTE");

    @Mock
    UsuarioRepository usuarioRepository;
    @Mock
    ApplicationEventPublisher eventos;
    @Mock
    NotificacionClient notificacionClient;

    UsuarioService service;
    VerificacionCorreoService verificacion;

    @BeforeEach
    void preparar() {
        verificacion = new VerificacionCorreoService(usuarioRepository, new UsuarioMapper(), eventos, new Limitador(), 15,
                Clock.fixed(Instant.parse("2026-11-21T18:00:00Z"), ZoneId.of("America/Mexico_City")));
        service = new UsuarioService(usuarioRepository, new UsuarioMapper(), eventos, notificacionClient, verificacion);
        // save devuelve lo mismo que recibe; si no trae id (nuevo), le pone uno
        lenient().when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> {
            Usuario u = inv.getArgument(0);
            if (u.getId() == null) {
                u.setId(99L);
            }
            return u;
        });
    }

    // El registro lo hace ms-autenticacion con la llave interna; en las pruebas crear() usa ese contexto
    private UsuarioResponseDTO crear(UsuarioRequestDTO d) {
        return service.crear(d, UsuarioAutenticado.servicioInterno());
    }

    private UsuarioRequestDTO dto(TipoUsuario tipo, String numeroControl, String rfc, String email) {
        UsuarioRequestDTO d = new UsuarioRequestDTO();
        d.setNombre("Ana");
        d.setApellidos("Torres Bello");
        d.setTipoUsuario(tipo);
        d.setNumeroControl(numeroControl);
        d.setRfc(rfc);
        d.setEmail(email);
        d.setEmailVerificado(true); // las pruebas de siempre: cuenta ya verificada (las de verificar van aparte)
        return d;
    }

    private Usuario usuario(Long id, TipoUsuario tipo, EstadoUsuario estado) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setNombre("Ana");
        u.setApellidos("Torres Bello");
        u.setEmail("ana@ejemplo.test");
        u.setTipoUsuario(tipo);
        u.setNumeroControl(tipo == TipoUsuario.ESTUDIANTE ? "20520123" : null);
        u.setRfc(tipo == TipoUsuario.ESTUDIANTE || tipo == TipoUsuario.INVITADO ? null : "TOBA800101AAA");
        u.setEstado(estado);
        return u;
    }

    // ---------- Crear ----------

    @Test
    void crearEstudianteQuedaActivo() {
        when(usuarioRepository.findByEmail("ana@ejemplo.test")).thenReturn(Optional.empty());
        when(usuarioRepository.findByNumeroControl("20520123")).thenReturn(Optional.empty());

        UsuarioResponseDTO r = crear(dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test"));

        assertThat(r.getId()).isEqualTo(99L);
        assertThat(r.getEstado()).isEqualTo(EstadoUsuario.ACTIVO);
    }

    @Test
    void conNotificacionesConectadoElAvisoDiceQueSePidioNoQueLlego() {
        when(usuarioRepository.findByEmail("ana@ejemplo.test")).thenReturn(Optional.empty());
        when(usuarioRepository.findByNumeroControl("20520123")).thenReturn(Optional.empty());
        when(notificacionClient.disponible()).thenReturn(true);

        UsuarioResponseDTO r = crear(dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test"));

        assertThat(r.getAvisoCorreo())
                .isEqualTo("Se pidio el correo de bienvenida para ana@ejemplo.test; puede tardar unos minutos en llegar")
                .doesNotContain("Se envio");
    }

    @Test
    void sinNotificacionesElAvisoDiceQueNoSeEnvio() {
        when(usuarioRepository.findByEmail("ana@ejemplo.test")).thenReturn(Optional.empty());
        when(usuarioRepository.findByNumeroControl("20520123")).thenReturn(Optional.empty());

        UsuarioResponseDTO r = crear(dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test"));

        assertThat(r.getAvisoCorreo()).contains("no fue enviado");
    }

    @Test
    void estudianteSinNumeroDeControlEs400() {
        assertThatThrownBy(() -> crear(dto(TipoUsuario.ESTUDIANTE, null, null, "ana@ejemplo.test")))
                .isInstanceOf(ValidacionException.class)
                .hasMessageContaining("numeroControl");
    }

    @Test
    void docenteSinRfcEs400() {
        assertThatThrownBy(() -> crear(dto(TipoUsuario.DOCENTE, null, null, "doc@ejemplo.test")))
                .isInstanceOf(ValidacionException.class)
                .hasMessageContaining("RFC");
    }

    @Test
    void invitadoNoExigeDocumento() {
        when(usuarioRepository.findByEmail("inv@ejemplo.test")).thenReturn(Optional.empty());

        UsuarioResponseDTO r = crear(dto(TipoUsuario.INVITADO, null, null, "inv@ejemplo.test"));

        assertThat(r.getTipoUsuario()).isEqualTo(TipoUsuario.INVITADO);
    }

    @Test
    void emailRepetidoEs409() {
        when(usuarioRepository.findByEmail("ana@ejemplo.test")).thenReturn(Optional.empty());
        when(usuarioRepository.findByNumeroControl("20520123")).thenReturn(Optional.empty());
        when(usuarioRepository.existsByEmail("ana@ejemplo.test")).thenReturn(true);

        assertThatThrownBy(() -> crear(dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test")))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("email");
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void siEstabaInactivoSeReactivaLaMismaFila() {
        Usuario inactivo = usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.INACTIVO);
        when(usuarioRepository.findByEmail("ana@ejemplo.test")).thenReturn(Optional.of(inactivo));
        when(usuarioRepository.findByNumeroControl("20520123")).thenReturn(Optional.of(inactivo));

        UsuarioRequestDTO nuevo = dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test");
        nuevo.setTelefono("7470000000");
        UsuarioResponseDTO r = crear(nuevo);

        assertThat(r.getId()).isEqualTo(15L); // mismo id, no se crea otra fila
        assertThat(r.getEstado()).isEqualTo(EstadoUsuario.ACTIVO);
        assertThat(r.getTelefono()).isEqualTo("7470000000"); // con los datos nuevos
    }

    // ---------- Actualizar ----------

    @Test
    void nadieModificaElPerfilDeOtro() {
        assertThatThrownBy(() -> service.actualizar(20L, dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test"), ANA))
                .isInstanceOf(SinPermisoException.class);
    }

    @Test
    void elDuenoNoPuedeCambiarseElTipo() {
        when(usuarioRepository.findById(15L)).thenReturn(Optional.of(usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.ACTIVO)));

        assertThatThrownBy(() -> service.actualizar(15L, dto(TipoUsuario.ADMINISTRADOR, null, "TOBA800101AAA", "ana@ejemplo.test"), ANA))
                .isInstanceOf(SinPermisoException.class)
                .hasMessageContaining("tipo de usuario");
    }

    @Test
    void cambiarTipoMandaAlertaAlUsuario() {
        when(usuarioRepository.findById(15L)).thenReturn(Optional.of(usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.ACTIVO)));

        service.actualizar(15L, dto(TipoUsuario.ORGANIZADOR, null, "TOBA800101AAA", "ana@ejemplo.test"), ADMIN);

        ArgumentCaptor<AlertaUsuarioEvent> alerta = ArgumentCaptor.forClass(AlertaUsuarioEvent.class);
        verify(eventos).publishEvent(alerta.capture());
        assertThat(alerta.getValue().usuarioId()).isEqualTo(15L);
        assertThat(alerta.getValue().mensaje()).contains("ESTUDIANTE").contains("ORGANIZADOR");
    }

    @Test
    void hacerloAdministradorAvisaALosDemasAdministradores() {
        when(usuarioRepository.findById(15L)).thenReturn(Optional.of(usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.ACTIVO)));
        when(usuarioRepository.findByTipoUsuarioAndEstado(TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO))
                .thenReturn(List.of(usuario(5L, TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO),
                        usuario(15L, TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)));

        service.actualizar(15L, dto(TipoUsuario.ADMINISTRADOR, null, "TOBA800101AAA", "ana@ejemplo.test"), SUPER);

        ArgumentCaptor<AlertaUsuarioEvent> alertas = ArgumentCaptor.forClass(AlertaUsuarioEvent.class);
        verify(eventos, times(2)).publishEvent(alertas.capture());
        // 1) al usuario que cambio de tipo, 2) al otro administrador (no a si mismo)
        assertThat(alertas.getAllValues()).extracting(AlertaUsuarioEvent::usuarioId).containsExactly(15L, 5L);
    }

    // ---------- Ultimo administrador ----------

    @Test
    void noSePuedeDesactivarAlUltimoAdministrador() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(5L, TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)));
        when(usuarioRepository.countByTipoUsuarioAndEstado(TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)).thenReturn(1L);

        assertThatThrownBy(() -> service.cambiarEstado(5L, EstadoUsuario.INACTIVO, ADMIN))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("ultimo ADMINISTRADOR");
    }

    @Test
    void conOtroAdministradorSiSePuedeDesactivar() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(5L, TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)));
        when(usuarioRepository.countByTipoUsuarioAndEstado(TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)).thenReturn(2L);

        assertThat(service.cambiarEstado(5L, EstadoUsuario.INACTIVO, ADMIN).getEstado()).isEqualTo(EstadoUsuario.INACTIVO);
    }

    @Test
    void noSeLePuedeQuitarElRolAlUltimoAdministrador() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(5L, TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)));
        when(usuarioRepository.countByTipoUsuarioAndEstado(TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)).thenReturn(1L);

        assertThatThrownBy(() -> service.actualizar(5L, dto(TipoUsuario.DOCENTE, null, "TOBA800101AAA", "ana@ejemplo.test"), SUPER))
                .isInstanceOf(ConflictoException.class);
    }

    // ---------- Borrado logico ----------

    @Test
    void deleteSoloDesactivaYAvisa() {
        Usuario ana = usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.ACTIVO);
        when(usuarioRepository.findById(15L)).thenReturn(Optional.of(ana));

        service.desactivar(15L, ADMIN);

        assertThat(ana.getEstado()).isEqualTo(EstadoUsuario.INACTIVO);
        verify(usuarioRepository, never()).deleteById(anyLong());
        verify(eventos).publishEvent(any(AlertaUsuarioEvent.class));
    }

    @Test
    void laCompensacionDelRegistroNoMandaCorreo() {
        Usuario ana = usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.ACTIVO);
        when(usuarioRepository.findById(15L)).thenReturn(Optional.of(ana));

        service.desactivar(15L, UsuarioAutenticado.servicioInterno());

        assertThat(ana.getEstado()).isEqualTo(EstadoUsuario.INACTIVO);
        verify(eventos, never()).publishEvent(any(AlertaUsuarioEvent.class));
        verify(notificacionClient, never()).disponible();
    }
    // ---------- Verificacion del correo al crear y al cambiar el correo ----------

    @Test
    void crearSinEmailVerificadoQuedaSinVerificarYMandaElCodigo() {
        when(usuarioRepository.findByEmail("ana@ejemplo.test")).thenReturn(Optional.empty());
        when(usuarioRepository.findByNumeroControl("20520123")).thenReturn(Optional.empty());
        when(notificacionClient.disponible()).thenReturn(true);
        UsuarioRequestDTO d = dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test");
        d.setEmailVerificado(null); // asi llega del registro publico

        UsuarioResponseDTO r = crear(d);

        assertThat(r.isEmailVerificado()).isFalse();
        assertThat(r.getAvisoCorreo()).startsWith("Se pidio el codigo para confirmar el correo a ana@ejemplo.test");
        ArgumentCaptor<CodigoCorreoEvent> codigo = ArgumentCaptor.forClass(CodigoCorreoEvent.class);
        verify(eventos).publishEvent(codigo.capture());
        assertThat(codigo.getValue().codigo()).matches("[0-9]{6}");
        assertThat(codigo.getValue().bienvenida()).isTrue();
        verify(eventos, never()).publishEvent(any(UsuarioCreadoEvent.class)); // no manda dos correos
    }

    @Test
    void crearConEmailVerificadoNoPideCodigo() {
        when(usuarioRepository.findByEmail("ana@ejemplo.test")).thenReturn(Optional.empty());
        when(usuarioRepository.findByNumeroControl("20520123")).thenReturn(Optional.empty());

        UsuarioResponseDTO r = crear(dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test"));

        assertThat(r.isEmailVerificado()).isTrue();
        verify(eventos, never()).publishEvent(any(CodigoCorreoEvent.class));
    }

    @Test
    void cambiarElCorreoPideVerificarElNuevoYAvisaAlAnterior() {
        Usuario ana = usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.ACTIVO);
        when(usuarioRepository.findById(15L)).thenReturn(Optional.of(ana));

        UsuarioResponseDTO r = service.actualizar(15L, dto(TipoUsuario.ESTUDIANTE, "20520123", null, "nuevo@ejemplo.test"), ANA);

        assertThat(r.isEmailVerificado()).isFalse();
        ArgumentCaptor<Object> eventosPublicados = ArgumentCaptor.forClass(Object.class);
        verify(eventos, times(2)).publishEvent(eventosPublicados.capture());
        CodigoCorreoEvent codigo = (CodigoCorreoEvent) eventosPublicados.getAllValues().get(0);
        AlertaUsuarioEvent alerta = (AlertaUsuarioEvent) eventosPublicados.getAllValues().get(1);
        assertThat(codigo.email()).isEqualTo("nuevo@ejemplo.test");
        assertThat(alerta.emailDestino()).isEqualTo("ana@ejemplo.test");
        assertThat(alerta.mensaje()).contains("ana@ejemplo.test").contains("nuevo@ejemplo.test");
    }

    @Test
    void actualizarSinCambiarElCorreoNoPideVerificar() {
        Usuario ana = usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.ACTIVO);
        when(usuarioRepository.findById(15L)).thenReturn(Optional.of(ana));

        UsuarioResponseDTO r = service.actualizar(15L, dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test"), ANA);

        assertThat(r.isEmailVerificado()).isTrue();
        verify(eventos, never()).publishEvent(any(CodigoCorreoEvent.class));
    }
    // ---------- Verificacion en dos pasos ----------

    static final UsuarioAutenticado ADMIN_SIN_DOS_PASOS = new UsuarioAutenticado(5L, "ADMIN", "ADMINISTRADOR", true);

    @Test
    void unAdministradorSinDosPasosNoEditaElPerfilDeOtro() {
        assertThatThrownBy(() -> service.actualizar(15L,
                dto(TipoUsuario.ESTUDIANTE, "20520123", null, "ana@ejemplo.test"), ADMIN_SIN_DOS_PASOS))
                .isInstanceOf(DosPasosRequeridoException.class);
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void unAdministradorSinDosPasosSiEditaSuPropioPerfil() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(5L, TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)));

        UsuarioResponseDTO r = service.actualizar(5L,
                dto(TipoUsuario.ADMINISTRADOR, null, "TOBA800101AAA", "ana@ejemplo.test"), ADMIN_SIN_DOS_PASOS);

        assertThat(r.getId()).isEqualTo(5L);
    }

    // ---------- SUPER ADMINISTRADOR (26-nov-2026) ----------

    private Usuario superAdmin(Long id) {
        Usuario u = usuario(id, TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO);
        u.setSuperAdministrador(true);
        return u;
    }

    @Test
    void unAdministradorNormalNoPuedeEditarAlSuperAdministrador() {
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(superAdmin(1L)));

        assertThatThrownBy(() -> service.actualizar(1L,
                dto(TipoUsuario.ADMINISTRADOR, null, "TOBA800101AAA", "nuevo@ejemplo.test"), ADMIN))
                .isInstanceOf(SinPermisoException.class)
                .hasMessageContaining("super administrador");
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void unAdministradorNormalNoPuedeDesactivarAlSuperAdministrador() {
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(superAdmin(1L)));

        assertThatThrownBy(() -> service.cambiarEstado(1L, EstadoUsuario.INACTIVO, ADMIN))
                .isInstanceOf(SinPermisoException.class);
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void elSuperAdministradorSiPuedeEditarAlSuperAdministrador() {
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(superAdmin(1L)));

        UsuarioResponseDTO r = service.actualizar(1L,
                dto(TipoUsuario.ADMINISTRADOR, null, "TOBA800101AAA", "nuevo@ejemplo.test"), SUPER);

        assertThat(r.isSuperAdministrador()).isTrue();
    }

    @Test
    void unAdministradorNormalNoPuedeCrearOtroAdministrador() {
        when(usuarioRepository.findById(15L)).thenReturn(Optional.of(usuario(15L, TipoUsuario.ESTUDIANTE, EstadoUsuario.ACTIVO)));

        assertThatThrownBy(() -> service.actualizar(15L,
                dto(TipoUsuario.ADMINISTRADOR, null, "TOBA800101AAA", "ana@ejemplo.test"), ADMIN))
                .isInstanceOf(SinPermisoException.class)
                .hasMessageContaining("crear o quitar administradores");
    }

    @Test
    void noSePuedeDesactivarAlUltimoSuperAdministrador() {
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(superAdmin(1L)));
        // Hay otros ADMINISTRADOR, pero es el unico SUPER ADMINISTRADOR
        when(usuarioRepository.countByTipoUsuarioAndEstado(TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO)).thenReturn(2L);
        when(usuarioRepository.countByEstadoAndSuperAdministradorTrue(EstadoUsuario.ACTIVO)).thenReturn(1L);

        assertThatThrownBy(() -> service.cambiarEstado(1L, EstadoUsuario.INACTIVO, SUPER))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("SUPER ADMINISTRADOR");
    }

    @Test
    void soloLaLlaveInternaPuedeCrearUnSuperAdministrador() {
        UsuarioRequestDTO d = dto(TipoUsuario.ADMINISTRADOR, null, "TOBA800101AAA", "root@ejemplo.test");
        d.setSuperAdministrador(true);
        // Desde la llave interna (ms-autenticacion al arrancar): si queda como super
        assertThat(service.crear(d, UsuarioAutenticado.servicioInterno()).isSuperAdministrador()).isTrue();
        // Desde un ADMINISTRADOR normal: se ignora
        UsuarioRequestDTO d2 = dto(TipoUsuario.ADMINISTRADOR, null, "ROBA800101AAA", "otro@ejemplo.test");
        d2.setSuperAdministrador(true);
        assertThat(service.crear(d2, ADMIN).isSuperAdministrador()).isFalse();
    }
}
