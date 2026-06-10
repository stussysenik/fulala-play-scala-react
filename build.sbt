/**
 * FULALA monolith — sbt multi-module build.
 *
 * Three-layer server architecture (see docs/superpowers/specs/2026-06-10-fulala-platform-design.md):
 *
 *   server/core     Fulax — the owned reactive data core (Convex replacement).
 *                   Knows nothing about restaurants: schema DSL, function registry,
 *                   reactive engine, auth, storage, scheduler.
 *
 *   server/modules  Domain modules (menu, orders, tables, …). Each module is
 *                   schemas + functions + tests. Depends only on core interfaces.
 *
 *   server/app      The Play 3 application: HTTP/WS edge, wiring, config.
 *                   Thin by design — all behaviour lives in core + modules.
 *
 * Why this split: compile-time enforcement of the dependency direction
 * (app → modules → core) so domain code can never reach into the web layer,
 * and core stays portable to any future transport.
 */

ThisBuild / scalaVersion := "3.3.6"
ThisBuild / organization := "cz.fulala"
ThisBuild / versionScheme := Some("early-semver")

// Fail loudly on warnings we care about; Scala 3 keeps this list short and useful.
ThisBuild / scalacOptions ++= Seq(
  "-deprecation",
  "-feature",
  "-unchecked",
  "-Wunused:imports"
)

val PekkoVersion = "1.1.5"

lazy val core = (project in file("server/core"))
  .settings(
    name := "fulax-core",
    libraryDependencies ++= Seq(
      // Actor runtime powering the invalidation bus and scheduler.
      "org.apache.pekko" %% "pekko-actor-typed" % PekkoVersion,
      "org.apache.pekko" %% "pekko-stream"      % PekkoVersion,
      // JSON for the wire protocol and the JSONB document column.
      "org.playframework" %% "play-json" % "3.0.5",
      // Postgres access: plain JDBC + Hikari pooling. We deliberately skip a
      // heavyweight ORM — the Fulax schema DSL owns the SQL it generates.
      "org.postgresql" % "postgresql" % "42.7.7",
      "com.zaxxer"     % "HikariCP"   % "6.3.3",
      // Password hashing for adminUsers (port of the source repos' auth).
      "at.favre.lib" % "bcrypt" % "0.10.2",
      "org.slf4j" % "slf4j-api" % "2.0.17",
      // Tests run against a real Postgres without Docker: zonky downloads
      // platform-native binaries, so CI and this machine behave identically.
      "io.zonky.test" % "embedded-postgres" % "2.1.0"  % Test,
      "org.scalatest" %% "scalatest"        % "3.2.19" % Test,
      "org.apache.pekko" %% "pekko-actor-testkit-typed" % PekkoVersion % Test,
      "ch.qos.logback" % "logback-classic" % "1.5.18" % Test
    )
  )

lazy val modules = (project in file("server/modules"))
  .dependsOn(core % "compile->compile;test->test")
  .settings(
    name := "fulala-modules",
    libraryDependencies ++= Seq(
      "org.scalatest" %% "scalatest" % "3.2.19" % Test
    )
  )

lazy val app = (project in file("server/app"))
  .enablePlugins(PlayScala)
  .dependsOn(modules)
  .settings(
    name := "fulala-app",
    libraryDependencies ++= Seq(
      guice,
      // Play 3.0 ships Pekko 1.0; core uses 1.1 — every pekko artifact must
      // agree on one version, so pin the stragglers Play brings in.
      "org.apache.pekko" %% "pekko-serialization-jackson" % PekkoVersion,
      "org.apache.pekko" %% "pekko-slf4j"                 % PekkoVersion,
      "org.scalatestplus.play" %% "scalatestplus-play" % "7.0.2" % Test
    ),
    // Play generates routes/twirl sources that trip strict unused warnings.
    scalacOptions -= "-Wunused:imports"
  )

lazy val root = (project in file("."))
  .aggregate(core, modules, app)
  .settings(
    name := "fulala",
    publish / skip := true
  )
