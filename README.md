# Home Repair Service Hub

Spring Boot REST API connecting homeowners with local service providers for repair requests, competitive quoting, transactional booking, job tracking, and in-app notifications.

## Project Structure

```text
.
├── .mvn/wrapper/maven-wrapper.properties
├── mvnw
├── mvnw.cmd
├── pom.xml
├── postman/
│   └── home-repair-service-hub.postman_collection.json
└── src/
    ├── main/
    │   ├── java/edu/sst/homerepairservicehub/
    │   │   ├── HomeRepairServiceHubApplication.java
    │   │   ├── controller/
    │   │   ├── dto/
    │   │   ├── entity/
    │   │   ├── exception/
    │   │   ├── repository/
    │   │   ├── security/
    │   │   └── service/
    │   └── resources/application.properties
    └── test/
        ├── java/edu/sst/homerepairservicehub/
        │   ├── HomeRepairServiceHubApplicationTests.java
        │   └── HomeRepairApiIntegrationTests.java
        └── resources/application.properties
```

## Key Features

- **JWT Authentication & Role-Based Access Control**: `CUSTOMER` and `PROVIDER` roles with ownership checks enforced in the backend.
- **Address Privacy**: `exactAddress` is redacted (`null`) on open requests and only revealed to the owning customer and the booked provider.
- **Photo Upload**: Customers can upload repair photos via `POST /api/requests/{id}/photo` (`multipart/form-data`).
- **One Active Quote Per Provider**: Providers can have at most one `PENDING` quote per open request and may withdraw pending quotes.
- **Concurrency-Safe Booking**: Accepting a quote acquires a pessimistic write lock on the `RepairRequest`, enforces a unique `repair_request_id` constraint on `bookings`, closes competing pending quotes in the same transaction, and rejects concurrent/subsequent acceptances with `409 Conflict`.
- **Job Tracking & Notifications**: Providers transition bookings `SCHEDULED -> IN_PROGRESS -> COMPLETED`, triggering in-app notifications for the winning provider and customer.

## Setup & Test Commands

### Run Tests
```bash
./mvnw test
```
On Windows PowerShell:
```powershell
.\mvnw.cmd test
```

### Run Locally
```bash
./mvnw spring-boot:run
```

## API Endpoints

| Method | Endpoint | Role | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Public | Register as `CUSTOMER` or `PROVIDER` |
| `POST` | `/api/auth/login` | Public | Login and receive JWT token |
| `POST` | `/api/requests` | `CUSTOMER` | Create a repair request |
| `GET` | `/api/requests` | Authenticated | Filter open requests (`?category=&area=`) |
| `GET` | `/api/requests/mine` | `CUSTOMER` | List own repair requests |
| `GET` | `/api/requests/{id}` | Authenticated | View request (`exactAddress` redacted unless owner or booked provider) |
| `POST` | `/api/requests/{id}/photo` | `CUSTOMER` | Upload photo (`file`) for own request |
| `GET` | `/api/requests/{id}/photo/{filename}` | Authenticated | Fetch uploaded photo |
| `POST` | `/api/requests/{id}/cancel` | `CUSTOMER` | Cancel an open request |
| `POST` | `/api/requests/{id}/quotes` | `PROVIDER` | Submit a quote on an open request |
| `GET` | `/api/requests/{id}/quotes` | `CUSTOMER` | Compare quotes on own request |
| `GET` | `/api/quotes/mine` | `PROVIDER` | List own submitted quotes |
| `POST` | `/api/quotes/{quoteId}/withdraw` | `PROVIDER` | Withdraw a pending quote |
| `POST` | `/api/quotes/{quoteId}/accept` | `CUSTOMER` | Accept quote, create booking, close competing quotes |
| `GET` | `/api/bookings` | Authenticated | List own bookings |
| `GET` | `/api/bookings/{id}` | Authenticated | View booking (participants only) |
| `POST` | `/api/bookings/{id}/start` | `PROVIDER` | Start scheduled booking (`IN_PROGRESS`) |
| `POST` | `/api/bookings/{id}/complete` | `PROVIDER` | Complete in-progress booking (`COMPLETED`) |
| `GET` | `/api/notifications` | Authenticated | List own notifications |
| `PATCH` | `/api/notifications/{id}/read` | Authenticated | Mark notification as read |

## Postman Demo

Import [home-repair-service-hub.postman_collection.json](postman/home-repair-service-hub.postman_collection.json) into Postman and run requests 1 through 12 in order to walk through the complete plumbing repair flow.
