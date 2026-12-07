<div align="center">

<img src="frontend/public/favicon.svg" width="96" alt="IcaStay: sol y dunas de Ica" />

# IcaStay

**Descubre Ica. Encuentra tu alojamiento. Reserva con confianza.**

Plataforma web de reservas hoteleras con un asistente inteligente capaz de consultar disponibilidad y gestionar reservas mediante conversación.

![Versión](https://img.shields.io/badge/versión-v1.0.0-234E42?style=flat-square)
![Estado](https://img.shields.io/badge/estado-en_producción-234E42?style=flat-square)
![Proyecto](https://img.shields.io/badge/UTP-2026--II-D4A373?style=flat-square)

[**Explorar IcaStay**](https://icastay-frontend.vercel.app/) · [API / Health](https://icastay-backend.onrender.com/actuator/health) · [Versión v1.0.0](https://github.com/MiguelAlarconDev/curso-integrador-Ica_Stay/tree/v1.0.0)

Proyecto grupal · Universidad Tecnológica del Perú · Curso Integrador I – Sistemas Software

</div>

---

## Índice

- [Sobre el proyecto](#sobre-el-proyecto)
- [Funcionalidades](#funcionalidades)
- [IcaStay AI 2.0](#icastay-ai-20)
- [Arquitectura y tecnologías](#arquitectura-y-tecnologías)
- [Seguridad e integridad](#seguridad-e-integridad)
- [Ejecución local](#ejecución-local)
- [API REST](#api-rest)
- [Calidad y validación](#calidad-y-validación)
- [Documentación y evolución](#documentación-y-evolución)

## Sobre el proyecto

IcaStay centraliza la búsqueda de alojamientos, la consulta de habitaciones y la gestión de reservas en Ica, Perú. Conecta a huéspedes, administradores hoteleros y administradores de plataforma en una misma aplicación.

Su diferenciador es **IcaStay AI**, un asistente público que combina lenguaje natural, información turística de referencia y operaciones controladas por el backend. No se limita a responder preguntas: permite seleccionar una habitación disponible y preparar una reserva sin salir de la conversación.

> Versión académica funcional desplegada en la nube. Los pagos son simulados: no se realizan cargos bancarios reales.

## Funcionalidades

| Experiencia | Capacidades |
| --- | --- |
| Visitante | Catálogo público, búsqueda y filtros, detalle de hoteles, galerías, disponibilidad, precios y chatbot sin iniciar sesión. |
| `USER` | Registro e inicio de sesión, reservas para hasta cuatro huéspedes, pago simulado, historial y detalle de reservas, asistente con confirmación de acciones. |
| `HOTEL_ADMIN` | Gestión del perfil de su hotel, habitaciones, precios, estados, fotografías y reservas; filtros y actualización de estados de pago. |
| `SUPER_ADMIN` | Dashboard global, gestión de hoteles y administradores, consulta y edición de perfiles de usuarios, contraseñas y estados de cuenta. |

### Experiencia visual — Frontend 3.0

Interfaz responsive con Angular Material, componentes reutilizables, iconografía Lucide, estados de carga y error, galerías de hoteles y habitaciones, descripciones con Markdown seguro y favicon propio.

| Verde oasis | Arena | Marfil | Carbón |
| --- | --- | --- | --- |
| `#234E42` | `#D4A373` | `#FAF7F2` | `#26332F` |

Tipografías: Inter y Plus Jakarta Sans. La identidad visual se inspira en el oasis y las dunas de Ica.

### Ciclo de reserva

```mermaid
flowchart LR
    A[Buscar alojamiento] --> B[Consultar disponibilidad]
    B --> C[Seleccionar habitación]
    C --> D[Confirmar reserva]
    D --> E[PENDING_PAYMENT]
    E -->|Pago simulado aprobado| F[CONFIRMED]
    E -->|Vencimiento| G[EXPIRED]
    E -->|Cancelación permitida| H[CANCELLED]
```

La retención inicial es de 15 minutos. El backend determina la disponibilidad, el precio y el estado persistido; el frontend no es la autoridad sobre estos datos. El administrador hotelero puede actualizar su listado para consultar los estados vigentes.

## IcaStay AI 2.0

![Groq](https://img.shields.io/badge/Groq-Tool_Calling-F55036?style=flat-square)
![Ollama](https://img.shields.io/badge/Ollama-desarrollo_local-333333?style=flat-square)
![MongoDB](https://img.shields.io/badge/MongoDB-Atlas-47A248?style=flat-square&logo=mongodb&logoColor=white)

- Consultas abiertas en español sobre alojamientos y turismo, con recuperación de referencias turísticas locales (RAG).
- Búsqueda de hoteles, habitaciones, disponibilidad y cálculo de precios mediante herramientas controladas.
- Contexto conversacional persistente, resolución determinista de solicitudes frecuentes y opción de iniciar una conversación nueva.
- Reserva mediante lenguaje natural o botón **Reservar** en las tarjetas de habitaciones disponibles.
- Consulta de reservas propias y cancelación de reservas pendientes cuando corresponda.
- Confirmación explícita, revalidación de disponibilidad y precio, y protección contra operaciones duplicadas.

### De la conversación a la reserva

```mermaid
sequenceDiagram
    actor U as Huésped
    participant F as Angular
    participant B as Spring Boot
    participant G as Groq
    participant P as PostgreSQL
    participant M as MongoDB
    U->>F: Consultar habitaciones
    F->>B: Mensaje del chat
    opt Solicitud requiere modelo
        B->>G: Contexto y herramientas
        G-->>B: Solicitud de herramienta
    end
    B->>P: Consultar disponibilidad
    B-->>F: Tarjetas de habitaciones
    U->>F: Pulsar Reservar
    F->>B: Preparar acción
    B->>P: Revalidar habitación y precio
    B->>M: Persistir acción pendiente
    B-->>F: Tarjeta de confirmación
    U->>F: Confirmar explícitamente
    F->>B: Confirmar acción
    B->>P: Reserva e idempotencia en transacción
    B->>M: Registrar resultado de acción
    B-->>F: Reserva pendiente de pago
```

La preparación desde una tarjeta no consume tokens de Groq ni crea una reserva. El modelo no tiene acceso directo a las bases de datos ni autoridad para ejecutar escrituras. Las acciones requieren una cuenta USER, una sesión de chat válida y autorización del backend.

En producción se utiliza Groq con `openai/gpt-oss-120b`; para desarrollo local se admite Ollama con `qwen2.5:1.5b`. La escritura del agente se controla con `AI_RESERVATION_WRITES_ENABLED`, desactivada por defecto en la configuración del código.

## Arquitectura y tecnologías

Monorepositorio con frontend SPA, backend REST modular y servicios de persistencia especializados.

```mermaid
flowchart TB
    U[Visitante / USER / HOTEL_ADMIN / SUPER_ADMIN] --> F["Angular 22 · Vercel"]
    F -->|"HTTPS / REST / JWT"| B["Spring Boot 4 · Render"]
    B --> P[("PostgreSQL · Supabase")]
    B --> M[("MongoDB Atlas")]
    B --> S["Supabase Storage · fotografías"]
    B --> G["Groq · inferencia IA"]
    B -.-> O["Ollama · alternativa local"]
    B -.-> R["Referencias turísticas RAG"]
```

| Capa | Tecnología |
| --- | --- |
| Frontend | ![Angular](https://img.shields.io/badge/Angular-22-DD0031?style=flat-square&logo=angular) TypeScript, RxJS, Material/CDK 22.3.2, Lucide |
| Backend | ![Spring](https://img.shields.io/badge/Spring_Boot-4.1.1-6DB33F?style=flat-square&logo=springboot&logoColor=white) Java 21, Maven, Spring Security, Spring Data JPA, Actuator |
| Datos transaccionales | ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-4169E1?style=flat-square&logo=postgresql&logoColor=white) Supabase y migraciones Flyway V1–V5 |
| Datos conversacionales | MongoDB Atlas; historial, contexto y acciones del asistente |
| Imágenes | Supabase Storage en producción; almacenamiento local en desarrollo |
| Inteligencia artificial | Groq, Ollama, RAG, Tool Calling y lógica determinista |
| Infraestructura | Vercel, Render, Docker Compose y GitHub |
| Pruebas | Vitest, Spring Boot Test y pruebas de integración |

PostgreSQL conserva los datos de negocio y las operaciones idempotentes; MongoDB conserva el estado conversacional. Las fotografías se almacenan fuera de la base relacional, en el bucket privado `icastay-photos` en producción.

## Seguridad e integridad

- Autenticación JWT, autorización por roles y verificación de cuenta activa y versión de sesión en el servidor.
- Aislamiento de reservas por usuario y de gestión hotelera por hotel asignado.
- Validación de entradas, CORS con origen explícito y comprobación de origen para acciones del chat.
- JWT en sessionStorage; la sesión anónima del chat utiliza una cookie firmada.
- Historial conversacional con retención de 30 días y contexto del agente con expiración de 6 horas.
- Confirmación explícita y revalidación de datos antes de escribir reservas.
- Idempotencia persistente en PostgreSQL mediante `ai_reservation_operations` (Flyway V5), con recuperación de resultados ante interrupciones entre PostgreSQL y MongoDB.
- Secretos exclusivamente en configuración externa; nunca publicar claves, contraseñas o tokens en Git.

## Estructura del repositorio

```text
frontend/       Aplicación Angular y recursos visuales
backend/        API REST, seguridad, reservas y agente IA
docs/           Arquitectura, contratos, specs y decisiones
compose.yaml    PostgreSQL 17 para desarrollo local
.env.example    Plantilla de configuración sin secretos
AGENTS.md       Reglas de trabajo asistido por IA
README.md       Presentación general del proyecto
```

## Ejecución local

### Requisitos

- Java 21 y Maven.
- Node.js compatible con Angular 22 y npm (el proyecto declara npm 11.17.0).
- Docker con Compose.
- MongoDB local o Atlas para el asistente; Ollama o credenciales Groq si se desea utilizar IA.

### 1. Clonar y levantar PostgreSQL

Desde Git Bash:

```bash
git clone https://github.com/MiguelAlarconDev/curso-integrador-Ica_Stay.git
cd curso-integrador-Ica_Stay
cp .env.example .env
# Editar .env: establecer DB_PASSWORD y añadir JWT_SECRET seguro.
docker compose --env-file .env up -d postgres
```

No sobrescribir un archivo .env existente. PostgreSQL queda disponible en localhost:5433, base ica_stay. Compose solo inicia PostgreSQL; MongoDB y Ollama se configuran por separado.

### 2. Iniciar el backend

En otra terminal Git Bash, desde la raíz:

```bash
set -a
source .env
set +a
cd backend
mvn spring-boot:run
```

Flyway aplica las migraciones pendientes. Comprobar [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health).

### 3. Iniciar el frontend

En otra terminal, desde la raíz:

```bash
cd frontend
npm ci
npm start
```

Abrir [http://localhost:4200](http://localhost:4200).

### Configuración del entorno

| Variable | Propósito |
| --- | --- |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Conexión PostgreSQL |
| `JWT_SECRET` | Firma de JWT; secreto obligatorio |
| `CORS_ALLOWED_ORIGIN` | Origen autorizado del frontend |
| `MONGODB_URI` | Base de datos conversacional |
| `AI_PROVIDER` | ollama o groq |
| `AI_BASE_URL`, `AI_MODEL` | Configuración de Ollama |
| `GROQ_API_KEY`, `GROQ_MODEL` | Configuración de Groq |
| `AI_SESSION_SIGNING_KEY`, `AI_SESSION_COOKIE_SECURE` | Firma y transporte de sesión del chat |
| `AI_TOOLS_ENABLED`, `AI_RESERVATION_WRITES_ENABLED` | Habilitación de herramientas y escrituras |
| `PHOTO_STORAGE_PROVIDER` | local o supabase |
| `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY` | Almacenamiento remoto; exclusivamente backend |

Para activar el agente con MongoDB, preparar los índices TTL y de búsqueda requeridos por la implementación. La creación automática de índices está desactivada. No utilizar credenciales de producción para pruebas locales.

## API REST

Selección de endpoints representativos (no es un catálogo exhaustivo):

| Método | Endpoint | Acceso |
| --- | --- | --- |
| GET | `/api/v1/hotels` | Público |
| GET | `/api/v1/hotels/{id}/rooms` | Público |
| POST | `/api/v1/auth/register` | Público |
| POST | `/api/v1/auth/login` | Público |
| POST | `/api/v1/reservations` | USER |
| GET | `/api/v1/reservations/me` | USER |
| GET | `/api/v1/admin/hotel/reservations` | HOTEL_ADMIN |
| GET | `/api/v1/superadmin/dashboard` | SUPER_ADMIN |
| POST | `/api/v1/ai/actions/prepare` | USER y sesión de chat |
| POST | `/api/v1/ai/actions/{id}/confirm` | USER y sesión de chat |
| GET | `/actuator/health` | Salud del servicio |

## Calidad y validación

Resultados reportados al cierre de v1.0.0, 6 de diciembre de 2026:

| Validación | Resultado |
| --- | ---: |
| Backend | 600 exitosas / 617 totales |
| Backend omitidas | 17 |
| Frontend | 558 / 558 |
| **Total automatizadas exitosas** | **1 158** |
| Fallos en última regresión | 0 |
| QA manual final de IA y favicon | 34 / 34 |
| Build de producción | Correcto |

Las 17 pruebas omitidas requieren configuración de MongoDB real. El bundle inicial de 578,7 kB supera el presupuesto de advertencia de 500 kB. Se observaron inconsistencias intermitentes en disponibilidad y detección de reservas pendientes durante QA anterior; no se afirma que estén erradicadas. Los pagos son simulados y no existe un flujo de reembolso de pagos confirmados.

Ejecutar pruebas desde las carpetas correspondientes:

```bash
# backend/
mvn test

# frontend/
npm test -- --watch=false
npm run test:lucide
npm run build
```

## Documentación y evolución

- [Arquitectura](docs/architecture/architecture.md) y [decisiones](docs/decisions/architecture-decisions.md).
- [Documentación técnica y especificaciones](docs/).
- [Backend](backend/README.md) y [Frontend](frontend/README.md): guías e historial de incrementos.
- [Reglas de colaboración](AGENTS.md).
- [Notion: arquitectura y seguimiento](https://app.notion.com/p/3e82918d49f4817f94f1c329d2ff194f?pvs=204).

Algunos documentos históricos describen etapas iniciales o componentes previstos; este README resume el alcance entregado en v1.0.0. Facturación, notificaciones especializadas y Redis no se presentan como funcionalidades entregadas.

| Etapa | Resultado |
| --- | --- |
| Fundamentos | PostgreSQL, Spring Boot, autenticación y catálogo Angular |
| Gestión hotelera | Roles, paneles administrativos, reservas y pagos simulados |
| Frontend 2.0 | Galerías, experiencia pública y asistente inicial |
| Despliegue cloud | Vercel, Render, Supabase, MongoDB Atlas y Groq |
| Frontend 3.0 | Sistema visual, mejoras funcionales y almacenamiento remoto |
| IA 2.0 | RAG, herramientas, contexto, agente de reservas e idempotencia |
| v1.0.0 | Reserva interactiva, favicon, QA final y consolidación en main |

El desarrollo siguió un enfoque incremental basado en especificaciones (Spec-Driven Development), pruebas y revisión antes de integrar cambios. Las 21 ramas de desarrollo se integraron y eliminaron al cierre, conservando el historial en main.

---

<div align="center">

**IcaStay · Tecnología al servicio del turismo de Ica**

Universidad Tecnológica del Perú · Curso Integrador I – Sistemas Software · 2026-II

[Visitar la aplicación](https://icastay-frontend.vercel.app/) · [Código fuente v1.0.0](https://github.com/MiguelAlarconDev/curso-integrador-Ica_Stay/tree/v1.0.0)

</div>
