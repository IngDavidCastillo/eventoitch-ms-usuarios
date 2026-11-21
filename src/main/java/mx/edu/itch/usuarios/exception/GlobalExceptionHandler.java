package mx.edu.itch.usuarios.exception;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;
import mx.edu.itch.usuarios.dto.ErrorResponseDTO;

/**
 * Convierte cualquier excepcion en la respuesta de error del contrato (seccion 4).
 * Asi el frontend siempre recibe la misma forma y solo tiene que leer "message".
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<ErrorResponseDTO> noEncontrado(RecursoNoEncontradoException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", ex.getMessage(), req, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponseDTO> rutaNoExiste(NoResourceFoundException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", "La ruta no existe", req, null);
    }

    @ExceptionHandler(ConflictoException.class)
    public ResponseEntity<ErrorResponseDTO> conflicto(ConflictoException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.CONFLICT, "CONFLICTO", ex.getMessage(), req, null);
    }

    /** Respaldo: si dos peticiones guardan el mismo email al mismo tiempo, la base lo rechaza. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponseDTO> duplicadoEnBase(DataIntegrityViolationException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.CONFLICT, "CONFLICTO",
                "Ya existe un usuario con ese email, numero de control o RFC", req, null);
    }

    @ExceptionHandler(ValidacionException.class)
    public ResponseEntity<ErrorResponseDTO> reglaDeNegocio(ValidacionException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", ex.getMessage(), req, null);
    }

    /** Falla alguna anotacion del DTO (@NotBlank, @Email, ...). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponseDTO> camposInvalidos(MethodArgumentNotValidException ex, HttpServletRequest req) {
        List<String> detalles = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", "Hay datos faltantes o con formato incorrecto", req, detalles);
    }

    /** JSON mal formado o un enum con un valor que no existe (por ejemplo "tipoUsuario": "ALUMNO"). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponseDTO> jsonInvalido(HttpMessageNotReadableException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", "El cuerpo de la peticion no es valido", req, null);
    }

    /** Un parametro de la URL con tipo incorrecto, por ejemplo /usuarios/abc o ?tipo=ALUMNO. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponseDTO> parametroInvalido(MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION",
                "El parametro '" + ex.getName() + "' tiene un valor invalido", req, null);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponseDTO> parametroFaltante(MissingServletRequestParameterException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION",
                "Falta el parametro '" + ex.getParameterName() + "'", req, null);
    }

    /** La foto pasa del limite de spring.servlet.multipart.max-file-size. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponseDTO> archivoGrande(MaxUploadSizeExceededException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", "La foto pesa mas de 2 MB", req, null);
    }

    /** PUT /usuarios/{id}/foto sin el campo "foto" o sin multipart/form-data. */
    @ExceptionHandler({ MissingServletRequestPartException.class, MultipartException.class })
    public ResponseEntity<ErrorResponseDTO> faltaArchivo(Exception ex, HttpServletRequest req) {
        return respuesta(HttpStatus.BAD_REQUEST, "VALIDACION",
                "Manda la imagen en el campo 'foto' (multipart/form-data)", req, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponseDTO> metodoNoPermitido(HttpRequestMethodNotSupportedException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.METHOD_NOT_ALLOWED, "VALIDACION",
                "El metodo " + ex.getMethod() + " no esta permitido en esta ruta", req, null);
    }

    /** 403: ADMINISTRADOR sin el codigo de la verificacion en dos pasos (contrato, seccion 4). */
    @ExceptionHandler(DosPasosRequeridoException.class)
    public ResponseEntity<ErrorResponseDTO> dosPasosRequerido(DosPasosRequeridoException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.FORBIDDEN, "DOS_PASOS_REQUERIDO", ex.getMessage(), req, null);
    }

    @ExceptionHandler({ SinPermisoException.class, AccessDeniedException.class })
    public ResponseEntity<ErrorResponseDTO> sinPermiso(RuntimeException ex, HttpServletRequest req) {
        String mensaje = ex instanceof SinPermisoException ? ex.getMessage() : "No tienes permiso para esta accion";
        return respuesta(HttpStatus.FORBIDDEN, "SIN_PERMISO", mensaje, req, null);
    }

    /** 503: un servicio externo (Twilio) no esta activo o no respondio. */
    @ExceptionHandler(ServicioNoDisponibleException.class)
    public ResponseEntity<ErrorResponseDTO> noDisponible(ServicioNoDisponibleException ex, HttpServletRequest req) {
        return respuesta(HttpStatus.SERVICE_UNAVAILABLE, "SERVICIO_NO_DISPONIBLE", ex.getMessage(), req, null);
    }

    /** 429: se pidieron demasiados codigos seguidos. Retry-After dice cuantos segundos esperar. */
    @ExceptionHandler(DemasiadasPeticionesException.class)
    public ResponseEntity<ErrorResponseDTO> demasiadas(DemasiadasPeticionesException ex, HttpServletRequest req) {
        ErrorResponseDTO cuerpo = new ErrorResponseDTO(429, "DEMASIADAS_PETICIONES", ex.getMessage(),
                req.getRequestURI(), null);
        return ResponseEntity.status(429).header("Retry-After", String.valueOf(ex.getSegundos())).body(cuerpo);
    }

    /** Cualquier otro error: se registra en el log, pero al cliente nunca se le manda el stack trace. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseDTO> errorInterno(Exception ex, HttpServletRequest req) {
        log.error("Error no controlado en {}", req.getRequestURI(), ex);
        return respuesta(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Ocurrio un error interno", req, null);
    }

    private ResponseEntity<ErrorResponseDTO> respuesta(HttpStatus status, String error, String mensaje,
            HttpServletRequest req, List<String> detalles) {
        ErrorResponseDTO cuerpo = new ErrorResponseDTO(status.value(), error, mensaje, req.getRequestURI(), detalles);
        return ResponseEntity.status(status).body(cuerpo);
    }
}
