# hawkBit DMF Server

The hawkBit Device Management Federation (DMF) Server is a standalone Spring Boot application that provides the DMF integration for hawkBit.

It should be started alongside at least one `hawkbit-mgmt-server` instance. The DMF Server communicates with hawkBit and device-management servers through RabbitMQ.

## Prerequisites

Before starting the DMF Server, ensure that you have:

- A Java runtime compatible with the current hawkBit release.
- A running RabbitMQ instance accessible to the DMF Server.
- A running hawkBit Management Server.
- A database configured for the DMF Server.

## Configuration

The DMF Server uses Spring Boot externalized configuration. Configuration properties can be supplied through `application.properties`, command-line arguments, or environment variables.

### Deployment model

The deployment model must be explicitly configured when DMF is enabled. hawkBit supports `DM_SERVER_FOR_ALL` out of the box.

Set the following environment variable:

```bash
export HAWKBIT_DMF_DEPLOYMENTMODEL=DM_SERVER_FOR_ALL
```

Alternatively, add the following property to your configuration:

```properties
hawkbit.dmf.deployment-model=DM_SERVER_FOR_ALL
```

**Security warning:** `DM_SERVER_FOR_ALL` means that the DM server is trusted for all tenants. hawkBit trusts the `tenant` header of incoming DMF messages. Anyone with access to publish messages to the DMF RabbitMQ exchange can therefore act on any tenant.

RabbitMQ credentials for the DMF virtual host must only be provided to trusted device-management servers. Never distribute these credentials to devices or tenant-scoped parties.

For more information, see [DMF Deployment Models](../../docs/device-management-federation-api.md#deployment-models).

### RabbitMQ configuration

The DMF Server uses RabbitMQ through Spring Cloud Stream and Spring AMQP.

Configure the RabbitMQ connection using Spring Boot RabbitMQ properties. For example:

```properties
spring.rabbitmq.host=localhost
spring.rabbitmq.port=5672
spring.rabbitmq.username=guest
spring.rabbitmq.password=guest
```

Use credentials and connection settings appropriate for your environment. Ensure that the configured RabbitMQ connection provides access to the DMF virtual host.

The DMF-specific listener defaults are:

| Property | Default |
| --- | --- |
| `spring.rabbitmq.listener.simple.prefetch` | `250` |
| `spring.rabbitmq.listener.simple.concurrency` | `1` |
| `spring.rabbitmq.listener.simple.max-concurrency` | `10` |
| `spring.rabbitmq.requested-heartbeat` | `60` |
| `hawkbit.dmf.rabbitmq.declaration-retries` | `10000` |

These properties can be overridden through the application configuration.

### Database configuration

The DMF Server module includes JDBC drivers for H2, PostgreSQL and MariaDB.

The following configuration profiles are provided:

| Profile | Configuration file | Database |
| --- | --- | --- |
| `postgresql` | `application-postgresql.properties` | PostgreSQL |
| `mysql` | `application-mysql.properties` | MariaDB |

To use PostgreSQL, activate the `postgresql` profile:

```bash
export SPRING_PROFILES_ACTIVE=postgresql
```

The supplied PostgreSQL profile uses the following example settings:

```properties
spring.jpa.database=POSTGRESQL
spring.datasource.url=jdbc:postgresql://localhost:5432/hawkbit
spring.datasource.username=postgres
spring.datasource.password=admin
spring.datasource.driverClassName=org.postgresql.Driver
```

To use MariaDB, activate the `mysql` profile:

```bash
export SPRING_PROFILES_ACTIVE=mysql
```

The supplied MariaDB profile uses:

```properties
spring.jpa.database=MYSQL
spring.datasource.url=jdbc:mariadb://localhost:3306/hawkbit
spring.datasource.username=root
spring.datasource.password=
spring.datasource.driverClassName=org.mariadb.jdbc.Driver
```

**Note:** The supplied database credentials are examples. Override them with credentials appropriate for your environment. Ensure that the selected database is available before starting the server. Configure the database profile and its connection properties before starting the server. The deployment model must also be configured independently.

## Running the DMF Server

Build the hawkBit project and ensure that the DMF Server executable JAR has been generated.

The deployment model must be configured before startup. For example, on Linux:

```bash
export HAWKBIT_DMF_DEPLOYMENTMODEL=DM_SERVER_FOR_ALL
java -jar hawkbit-dmf/hawkbit-dmf-server/target/hawkbit-dmf-server-0-SNAPSHOT.jar
```

On Windows PowerShell:

```powershell
$env:HAWKBIT_DMF_DEPLOYMENTMODEL = "DM_SERVER_FOR_ALL"
java -jar .\hawkbit-dmf\hawkbit-dmf-server\target\hawkbit-dmf-server-0-SNAPSHOT.jar
```

The application can also be started directly from an IDE using the main class:

```text
org.eclipse.hawkbit.app.dmf.DmfStart
```

## Clustering

hawkBit supports clustering with some constraints. The DMF Server participates in remote event communication using Spring Cloud Stream.

For details about event channels, remote events, and clustering considerations, see the [Clustering Guide](../../docs/clustering.md).

## Further Documentation

- [Device Management Federation API](../../docs/device-management-federation-api.md)
- [DMF Deployment Models](../../docs/device-management-federation-api.md#deployment-models)
- [Clustering Guide](../../docs/clustering.md)
- [Running hawkBit](../../docs/base-setup.md)
