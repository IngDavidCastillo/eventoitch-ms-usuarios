# ms-usuarios

Microservicio de **EventoITCH** que guarda el perfil de cada persona del sistema (datos personales, tipo de usuario y estado) y lo comparte por API. No guarda contraseñas ni emite tokens; eso lo hace `ms-autenticacion`.

- Java 21 · Spring Boot · Spring Data JPA · MySQL 8 · Spring Security + JWT · Lombok
- Puerto local: **8081**
- Base de datos: `db_usuarios`

## Cómo correrlo en local

> **Llaves:** el micro no arranca si `JWT_SECRET` es débil (menos de 32 caracteres, muy repetitiva o un texto de ejemplo como el de arriba) o si `INTERNAL_API_KEY` tiene menos de 16 caracteres o es igual a `JWT_SECRET`. Genera una al azar en PowerShell con `[Convert]::ToBase64String((1..48 | % { Get-Random -Max 256 }))`.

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
| `EUREKA_PREFER_IP` | `true` | Registrarse en Eureka con la IP (se elige sola la de Wi-Fi o Ethernet; se ignoran VirtualBox, Hyper-V, WSL, Bluetooth). En la nube `false` |
| `FOTOS_CARPETA` | `C:/EventoITCH/fotos` | Carpeta donde se guardan las fotos de perfil |
| `ALERTAS_SEGURIDAD` | `true` | Mandar los correos de seguridad a `ms-notificaciones` (`false` los apaga) |
| `AUTH_URL` | `http://localhost:8082` | URL de ms-autenticacion (para revisar que la sesión siga activa) |
| `AUTH_VALIDAR_SESION` | `true` | `false` solo revisa firma y expiración del token |

## Endpoints

Todos requieren `Authorization: Bearer <token>`, salvo `/actuator/health` y ver la foto. `ms-autenticacion` puede usar `X-Api-Key-Interna` en su lugar.

**Sesión:** en cada petición con token, ms-usuarios le pregunta a ms-autenticacion (`GET /api/v1/auth/validar`) si la sesión sigue activa. Un token de una sesión cerrada (logout, inactividad o login en otro lado) recibe **401** con el motivo. Por eso hay que arrancar ms-autenticacion junto con este servicio.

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
| PUT | `/api/v1/usuarios/{id}/foto` | El dueño del perfil o ADMINISTRADOR (`multipart/form-data`, campo `foto`) | 200 + usuario; 400 si no es JPG, PNG o WEBP o pesa más de 2 MB |
| GET | `/api/v1/usuarios/{id}/foto` | Público (para usarla en `<img>`) | 200 + imagen, o 404 si no tiene |
| DELETE | `/api/v1/usuarios/{id}/foto` | El dueño del perfil o ADMINISTRADOR | 200 + usuario con `fotografiaUrl: null` |

### Reglas de negocio

- `ESTUDIANTE` exige `numeroControl`; `DOCENTE`, `ADMINISTRADOR` y `ORGANIZADOR` exigen `rfc`; `INVITADO` ninguno.
- `email`, `numeroControl` y `rfc` no se repiten (409).
- No hay borrado físico: `DELETE` (administrador o llave interna) solo cambia el estado a `INACTIVO`. En la base el estado se guarda como número: 1 = ACTIVO, 0 = INACTIVO.
- Si un usuario `INACTIVO` se vuelve a registrar (mismo email, número de control o RFC), se reactiva la misma fila con los datos nuevos.
- Solo un ADMINISTRADOR puede cambiar el `tipoUsuario` en el `PUT`.
- Siempre queda al menos un ADMINISTRADOR activo: al último no se le puede desactivar (`DELETE` o `PATCH`) ni quitar el rol (`PUT`); responde 409. El primero lo crea `ms-autenticacion` al arrancar.
- **Foto de perfil:** se guarda en disco en `FOTOS_CARPETA` como `{id}.jpg`, `{id}.png` o `{id}.webp`; en la base solo va la ruta. El tipo se revisa por el contenido del archivo, no por su nombre.
- **Correos:** al crear una cuenta se manda el correo de bienvenida a `ms-notificaciones` (buscado en Eureka). También se avisa por correo cuando un administrador **cambia el tipo de usuario**, **desactiva** o **activa** una cuenta, y a los demás administradores cuando alguien pasa a ser **ADMINISTRADOR**. Se mandan después de guardar y en segundo plano: si `ms-notificaciones` falla, el cambio no falla. La desactivación por compensación del registro (llave interna) no manda correo.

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

## Documentación (Swagger)

Con el servicio corriendo, abre **http://localhost:8081/swagger-ui.html**: ahí están todas las rutas, los DTOs y los códigos de respuesta. Para probar una ruta protegida, da clic en **Authorize** y pega el token de `POST /api/v1/auth/login` (sin la palabra `Bearer`). El JSON de la API está en `/v3/api-docs`. `SWAGGER_HABILITADO=false` lo apaga.

## Pruebas

- **Unitarias:** `mvnw test`. Prueban las reglas de negocio de `UsuarioService`: documento según el tipo, email repetido, reactivación, permisos al actualizar, último administrador, borrado lógico y alertas.
- **Postman:** `postman/EventoITCH - ms-usuarios.postman_collection.json`. Impórtala, escribe la contraseña del ADMIN en la variable `password` (columna *Current value*, nunca en el archivo) y corre la colección completa con **Run collection** (necesita `ms-autenticacion` para el login). Prueba crear, duplicados (409), validaciones (400), consultas, lote, actualizar, estado y borrado lógico. Cada corrida crea un usuario de prueba con un sufijo al azar y al final lo desactiva. La subida de foto se prueba a mano (Body › form-data, campo `foto` de tipo File).

## Despliegue en la nube

Contrato: JAR nativo en **Railway** con **MySQL de Railway**.

1. En Railway: New Project › Deploy from GitHub repo › `eventoitch-ms-usuarios` (rama `main`). Railway detecta Maven y Java 21 (`system.properties`).
2. Settings › Build: comando `./mvnw -B -DskipTests package`. Settings › Deploy: comando `java -jar target/ms-usuarios-0.0.1-SNAPSHOT.jar`. Healthcheck: `/actuator/health`.
3. Agregar una base MySQL en el mismo proyecto y armar `DB_URL` con sus datos.
4. **Fotos de perfil:** agregar un Volume montado en `/data` y poner `FOTOS_CARPETA=/data/fotos`. Sin volumen, las fotos se borran en cada despliegue.
5. Variables propias: `INTERNAL_API_KEY` (la misma que ms-autenticacion), `AUTH_URL=https://` + la dirección de ms-autenticacion.
6. Settings › Networking › Generate Domain (puerto `8080`): esa es la URL pública (va en `EUREKA_HOSTNAME` y en el front).
7. Railway cobra por uso (plan Hobby, $5 al mes incluidos): en Workspace › Usage poner un límite duro de $5.

Variables comunes (además de las de la tabla de arriba):

| Variable | Valor en la nube |
| --- | --- |
| `DB_URL` | `jdbc:mysql://HOST:PUERTO/BASE?sslMode=REQUIRED&serverTimezone=America/Mexico_City` (los datos los da Railway en el servicio MySQL) |
| `JWT_SECRET` | La misma llave de todo el equipo (nunca en el código) |
| `EUREKA_ENABLED` / `EUREKA_URL` | `true` / `https://eventoitch-eureka.onrender.com/eureka` |
| `EUREKA_PREFER_IP` / `EUREKA_HTTP` / `EUREKA_HTTPS` | `false` / `false` / `true` (se registra con su nombre público y https:443) |
| `EUREKA_HOSTNAME` | `eventoitch-ms-usuarios-production.up.railway.app` |
| `AUTH_URL` | `https://app-da385a8b-7643-44a4-bbcd-17e19d0061f3.cleverapps.io` |
| `CORS_ORIGENES` | `http://localhost:5173,https://eventoitch-front.vercel.app` |

`PORT` lo pone el proveedor solo. Las pruebas no se corren al construir en la nube (`-DskipTests`): necesitan la base y ya corren en GitHub Actions.

**Apagar y prender (para no gastar):** en Railway, servicio › Deployments › ⋮ › *Remove* (primero ms-usuarios, luego MySQL). Para prender: ⋮ › *Redeploy* en el último despliegue (primero MySQL, luego ms-usuarios). Los datos y las fotos viven en los volúmenes y no se pierden.

## URL pública

https://eventoitch-ms-usuarios-production.up.railway.app (salud: `/actuator/health`)
