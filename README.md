# ms-usuarios

Microservicio de **EventoITCH** que guarda el perfil de cada persona del sistema (datos personales, tipo de usuario y estado) y lo comparte por API. No guarda contraseñas ni emite tokens; eso lo hace `ms-autenticacion`.

- Java 21 · Spring Boot · Spring Data JPA · MySQL 8 · Spring Security + JWT · Lombok
- Puerto local: **8081**
- Base de datos: `db_usuarios`

## Cómo correrlo en local

1. Tener MySQL 8 corriendo. La base `db_usuarios` se crea sola la primera vez (`createDatabaseIfNotExist=true`).
2. Crear `src/main/resources/application-local.properties` (no se sube a GitHub):

   ```properties
   spring.datasource.url=jdbc:mysql://localhost:3306/db_usuarios?createDatabaseIfNotExist=true&serverTimezone=America/Mexico_City
   spring.datasource.username=root
   spring.datasource.password=TU_PASSWORD
   jwt.secret=una-llave-de-al-menos-32-caracteres
   internal.api-key=una-llave-interna
   ```

3. En Eclipse: clic derecho en el proyecto › **Run As › Spring Boot App**.
4. Probar: `GET http://localhost:8081/actuator/health` debe responder `{"status":"UP"}`.

## Variables de entorno (nube)

| Variable | Ejemplo | Descripción |
| --- | --- | --- |
| `PORT` | `8081` | Puerto (Railway lo asigna solo) |
| `DB_URL` | `jdbc:mysql://host:3306/db_usuarios` | URL JDBC de la base |
| `DB_USERNAME` | `usuarios_app` | Usuario de la base |
| `DB_PASSWORD` | (secreto) | Contraseña de la base |
| `JWT_SECRET` | (secreto, 32+ caracteres) | La misma llave en todo el equipo |
| `INTERNAL_API_KEY` | (secreto) | Llave que usa `ms-autenticacion` en `X-Api-Key-Interna` |
| `EUREKA_ENABLED` | `true` | Registrarse en Eureka (por defecto `false`) |
| `EUREKA_URL` | `https://eureka-eventoitch.onrender.com/eureka` | URL del servidor Eureka |

## Endpoints

Todos requieren `Authorization: Bearer <token>`, salvo `/actuator/health`. `ms-autenticacion` puede usar `X-Api-Key-Interna` en su lugar.

| Método | Ruta | Quién puede | Respuesta |
| --- | --- | --- | --- |
| POST | `/api/v1/usuarios` | Llave interna o ADMINISTRADOR | 201 + usuario |
| GET | `/api/v1/usuarios?tipo=&estado=` | ADMINISTRADOR o llave interna | 200 + lista |
| GET | `/api/v1/usuarios/{id}` | Cualquier autenticado | 200 o 404 |
| GET | `/api/v1/usuarios/lote?ids=1,2,3` | Cualquier autenticado (otros microservicios) | 200 + lista |
| GET | `/api/v1/usuarios/numero-control/{numeroControl}` | Cualquier autenticado | 200 o 404 |
| PUT | `/api/v1/usuarios/{id}` | El dueño del perfil o ADMINISTRADOR | 200 + usuario |
| PATCH | `/api/v1/usuarios/{id}/estado` | ADMINISTRADOR | 200 + usuario |
| DELETE | `/api/v1/usuarios/{id}` | ADMINISTRADOR o llave interna (desactiva, estado 0) | 204 |

### Reglas de negocio

- `ESTUDIANTE` exige `numeroControl`; `DOCENTE`, `ADMINISTRADOR` y `ORGANIZADOR` exigen `rfc`; `INVITADO` ninguno.
- `email`, `numeroControl` y `rfc` no se repiten (409).
- No hay borrado físico: `DELETE` (administrador o llave interna) solo cambia el estado a `INACTIVO`. En la base el estado se guarda como número: 1 = ACTIVO, 0 = INACTIVO.
- Si un usuario `INACTIVO` se vuelve a registrar (mismo email, número de control o RFC), se reactiva la misma fila con los datos nuevos.
- Solo un ADMINISTRADOR puede cambiar el `tipoUsuario` en el `PUT`.
- Siempre queda al menos un ADMINISTRADOR activo: al último no se le puede desactivar (`DELETE` o `PATCH`) ni quitar el rol (`PUT`); responde 409. El primero lo crea `ms-autenticacion` al arrancar.

### Ejemplo: crear usuario

```json
{
  "nombre": "Ana",
  "apellidos": "Torres Bello",
  "numeroControl": "20520123",
  "email": "ana.torres@chilpancingo.tecnm.mx",
  "telefono": "7471234567",
  "tipoUsuario": "ESTUDIANTE"
}
```

### Formato de error

```json
{
  "timestamp": "2026-10-20T10:15:30",
  "status": 409,
  "error": "CONFLICTO",
  "message": "Ya existe un usuario con el email ana.torres@chilpancingo.tecnm.mx",
  "path": "/api/v1/usuarios",
  "detalles": []
}
```

## URL pública

Pendiente (Railway).
