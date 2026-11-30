# hawkBit JPA Hibernate Vendor integration

Implementation of [Hibernate](https://hibernate.org/) JPA vendor.

Contains the vendor specific `JpaConfiguration`, `Jpa` helpers, `Statistics`, the tenant resolution (`TenantIdentifier`)
and the base entity classes (`model.AbstractJpaBaseEntity`, `model.AbstractJpaTenantAwareBaseEntity`,
`model.EntityPropertyChangeListener`). `JpaConfiguration`, `Jpa`, `Statistics` and the base entity classes exist with
the same names in `hawkbit-repository-jpa-eclipselink`, so exactly one of the two vendor modules must be on the
classpath.

The JPA vendor is selected at build time via the Maven property `jpa.vendor` (default `eclipselink`, defined in
`hawkbit-repository-jpa/pom.xml`):

- profile `eclipselink` - active when `jpa.vendor` is not `hibernate`; adds `hawkbit-repository-jpa-eclipselink` and
  the EclipseLink static weaving (`eclipselink-maven-plugin`)
- profile `hibernate` - active with `-Djpa.vendor=hibernate`; adds this module and the Hibernate bytecode enhancement
  (`hibernate-maven-plugin`, `enhance` goal)

To build hawkBit with Hibernate:

```shell
mvn clean install -Djpa.vendor=hibernate
```

## Lazy loading

Hibernate runs without `hibernate.enable_lazy_load_no_trans`: lazy relations (and not initialized lazy proxies) can be
loaded only within the session that loaded the entity, otherwise a `LazyInitializationException` is thrown. EclipseLink
loads them silently, so code that works with EclipseLink may fail with Hibernate. Rules:

- load what is used outside the transaction with an entity graph (e.g. `DistributionSetManagement#getWithDetails`,
  `DistributionSetManagement#findWithArtifacts`, `DistributionSetTypeManagement#getWithModuleTypes`,
  `TargetTypeManagement#getWithDistributionSetTypes`), especially on event / AMQP listener threads that have no open
  session. Cached entities (by-id cache) are detached too
- a management method that gets an entity from the caller and navigates its lazy relations must use the managed
  instance (`AbstractJpaRepositoryManagement#managed`, `JpaManagementHelper#isDetached`)
- code run after commit (`AfterTransactionCommitExecutor`, e.g. event creation) must not navigate not initialized lazy
  relations - read them within the transaction (EclipseLink assigns ids of new entities on flush, so ids of new
  entities are available only after commit there)
- in tests, navigate lazy relations of returned entities within a transaction or re-read them with the needed graph

## Dialect

Spring derives `hibernate.dialect` from `spring.jpa.database`, which hawkBit always sets (e.g. for the Flyway script
location). `JpaConfiguration` drops this derived dialect, so Hibernate detects it from the JDBC metadata (e.g.
`MariaDBDialect` on MariaDB with `spring.jpa.database=MYSQL`) and doesn't log the HHH90000025 warning for an explicitly
set built-in dialect. The derived dialect is kept if `spring.jpa.database-platform` is set or if
`hibernate.boot.allow_jdbc_metadata_access` is `false` / `disallow` (otherwise Hibernate fails to start without
dialect). An explicit `hibernate.dialect` property always wins.

## toString of entities

The entities are bytecode enhanced and there are no entity hierarchies, so not initialized references are enhanced
proxies (instances of the entity class with only the id set), not `HibernateProxy`. `toString()` runs on them, so it
must not read non-id state of not initialized instances (see `AbstractJpaBaseEntity#toString`). Lazy relations are
printed only if loaded (`LazyToString#ifLoaded` in `hawkbit-repository-jpa`, with Lombok via `@ToString.Exclude` on the
field plus an `@ToString.Include` method with the same name), otherwise `<not loaded>` is printed.
