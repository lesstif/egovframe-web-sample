# AGENTS.md

## Language

**Always use English.** This applies to responses, generated documents and reports, code comments, Javadoc, commit messages, and pull request descriptions, and it overrides any personal or global language setting.

The only exception is localized content that must be in another language by definition, such as the Korean UI strings in `message-common.properties` and `message-common_ko.properties`. Keep existing Korean text as it is unless you are asked to translate it.

## Overview

A Spring MVC + JSP sample web application built on eGovFrame (Korean e-Government Standard Framework) 5.0.1. It contains three examples: a bulletin board (`sample`), a shop-style product catalog with an admin screen (`item`), and a private-document access security scenario (`document`).

## Tech stack

- Java 17 (compiled with `release 17`; a newer local JDK also works)
- Spring Framework 6.2.x, Jakarta EE 9 / Servlet 5.0, JSP + JSTL
- MyBatis through eGovFrame (`MapperConfigurer`, `@EgovMapper`)
- HSQLDB in-memory database (`jdbc:embedded-database` in `context-datasource.xml`)
- Lombok, Hibernate Validator, JUnit 5, AssertJ, Spring Test (MockMvc)
- Maven with WAR packaging. `pom.xml` has no parent POM: dependency and plugin versions are defined in its own `<properties>`, `<dependencyManagement>`, and `<pluginManagement>` (inlined from `org.egovframe.web:egovframe-web-config-parent:5.0.1`).

## Build and test

```bash
# Full test suite
mvn -B test

# Single test class / method
mvn -B test -Dtest=EgovItemControllerMvcTest
mvn -B test -Dtest='EgovItemControllerMvcTest#addRejectsSalePriceAbovePrice'

# Build the WAR (same as CI, tests skipped)
mvn -B package -Dmaven.test.skip=true
```

- The application compiles against Servlet API 5.0, but Spring Test 6.2 mocks need Servlet API 6.0. The Surefire configuration in `pom.xml` swaps in Servlet API 6.0 for the test run only, and `expressly` (an EL implementation) is a test dependency. Without these, MockMvc tests fail with errors such as `NoClassDefFoundError: jakarta/servlet/ServletConnection`. The old `-Ptest` profile is now empty and kept only so existing commands still work.
- A healthy `mvn -B test` run reports 91 tests with none skipped.
- Surefire only runs `**/*Test.java`. `TestEgovSampleControllerTestSelenium` needs a running server and Chrome, so it is a manual test and is excluded from the default build.
- CI (`.github/workflows/maven.yml`) only runs `mvn -B package -Dmaven.test.skip=true` on JDK 17. Run the tests locally to verify a change.
- `pom-web.xml` and `pom-core.xml` are project templates with placeholders such as `###GROUP_ID###`. The real build uses `pom.xml` only, so make dependency changes there.

## Running the app

- IDE: add a Tomcat 10.1 server in Eclipse and use **Run As > Run on Server**.
- Docker: build `target/egovframe-web-5.0.0.war` with `mvn package` first, then run `docker compose up --build`. The container deploys it as `app.war`, so the URL is `http://localhost:8080/app/`.
- Kubernetes: see `k8s/README.md` (NodePort 30000).

## Directory layout

```
src/main/java/egovframework/example/
  sample/    Bulletin board example (service, service/impl, web)
  item/      Product admin (/item/*) and shop (/shop/*) example
  document/  Private-document security scenario (document-security-demo profile only)
  cmmn/      Shared exception handlers, binding initializer, KRDS pagination renderer
src/main/resources/
  egovframework/spring/context-*.xml                Root application context
  egovframework/sqlmap/example/mappers/*.xml        MyBatis SQL mappers
  egovframework/message/message-common*.properties  Messages (default, _ko, _en)
  db/sampledb.sql, db/itemdb.sql                    HSQLDB schema and seed data
src/main/webapp/
  WEB-INF/web.xml
  WEB-INF/config/egovframework/springmvc/dispatcher-servlet.xml
  WEB-INF/jsp/egovframework/example/<module>/*.jsp
  css/, js/   KRDS design tokens and components (css/token, css/component, js/component)
src/test/java/egovframework/
  test/EgovTestAbstractSpring.java      Base class for service/mapper tests (@Transactional rollback)
  test/EgovTestAbstractSpringMvc.java   Base class for MockMvc tests
```

## Architecture and conventions

### Layers

Build features in the order `VO → Mapper → Service (interface) → ServiceImpl → Controller → JSP`. Use the `item` package as the reference implementation for new features.

- Put VOs and service interfaces in `<module>/service`, implementations and mapper interfaces in `<module>/service/impl`, and controllers in `<module>/web`.
- Service implementations extend `EgovAbstractServiceImpl` and are named with `@Service("name")`. Inject dependencies by name with `@Resource(name = "...")`.
- A mapper is an `@EgovMapper("name")` interface plus an XML file under `mappers/`. **When you add a new mapper package, add it to `MapperConfigurer.basePackage` in `context-mapper.xml`.**
- For a new table, add the schema and seed data to a `db/*.sql` file and register it with `jdbc:script` in `context-datasource.xml`. If you need generated IDs, add an `EgovTableIdGnrServiceImpl` bean to `context-idgen.xml` (it uses the `IDS` table).
- Read settings such as page size from the `propertiesService` bean in `context-properties.xml`.

### Spring contexts

- The root context (`context-*.xml`) scans everything except `@Controller`, and `dispatcher-servlet.xml` scans only `@Controller`. Keep this split when adding beans.
- The AOP config in `context-aspect.xml` hands exceptions thrown by `egovframework.example..impl.*Impl` methods to the eGovFrame exception handlers. Service implementation class names must end in `Impl`.
- `SimpleMappingExceptionResolver` maps exceptions to views such as `cmmn/egovError` and `cmmn/dataAccessFailure`. When data is missing, follow the existing pattern and throw `BaseRuntimeException(processException("info.nodata.msg"))`.

### Web layer

- Every request URL must end in `.do`. The `DispatcherServlet`, the encoding filter, and `HTMLTagFilter` are all mapped to `*.do` only.
- View names are paths relative to `/WEB-INF/jsp/egovframework/example/` (for example `item/egovItemList`).
- `HTMLTagFilter` turns `& < > " '` in request parameters into HTML entities. Forms that must store the original text register `EgovUnescapeStringEditor` in `@InitBinder`, and JSPs always escape output with `<c:out>` or the `form:` tags.
- Validate input with Bean Validation annotations on the VO. Handle rules that annotations cannot express, such as code values or cross-field checks, in the controller with `BindingResult.rejectValue` (see `EgovItemController.validateCodes`).
- Put user-facing text behind message keys and add each key to all three files: `message-common.properties`, `message-common_ko.properties`, and `message-common_en.properties`. Write Korean text in the default and `_ko` files as `\uXXXX` Unicode escapes.
- Screens use KRDS (Korea Design System) tokens and component classes. List pagination uses the `krds` renderer.

### Code style

- Indent Java with tabs. Files are UTF-8.
- Give new classes the Apache License header and a Javadoc block with `@author`, `@since`, and `@version`, like the existing files (written in English, per the language rule above).
- Lombok is available (`provided` scope, annotation processor configured).

## Writing tests

- Service and mapper tests extend `EgovTestAbstractSpring`. It is `@Transactional`, so each test is rolled back.
- Controller tests extend `EgovTestAbstractSpringMvc` and use its `mockMvc` field. This base class loads every `context-*.xml` plus `dispatcher-servlet.xml`.
- **MockMvc requests are not rolled back, and the in-memory database is shared across test classes through Spring's test context cache.** Do not send successful data-changing requests from MockMvc tests. Other tests depend on the seed data counts (for example 10 rows on the admin list and 12 on the shop list) and will break.
- For controller logic that does not need a context, such as validation results or view names, construct the controller directly and unit test it (see the `*RedirectTest` classes).
- To check JSP content, read the file from `src/main/webapp` in a resource test, following the `*JspResourceTest` and `*Jsp*Test` classes.
- Test class names must end in `Test` for Surefire to run them.

## Security scenario (`document` module)

- Every bean in the `document` package is `@Profile("document-security-demo")`. In the default app and default tests, `/security-demo/*.do` must return 404, and `PrivateDocumentProfileTest` checks this.
- `/security-demo/privateDocument.do` returns a document only to a signed-in user who can read the workspace that owns it. `PrivateDocumentService.read` checks authentication first (401), then looks up the document (404 when missing), then calls `WorkspaceReadPolicy.requireRead` with the workspace ID stored on the document (403). Never take the workspace ID for this check from the request.
- Denied access uses `ResponseStatusException` with no reason, the same as `/security-demo/workspace.do`, so no document content or metadata is written to the response. Keep that convention for new endpoints in this module.
- `PrivateDocumentMvcTest` and `PrivateDocumentServiceTest` cover the authorized reader, the signed-in user without workspace read access, and the unauthenticated request, all with the synthetic `workspace-alpha` / `workspace-beta` data in `DemoDocumentStore`. They run in the default build:

  ```bash
  mvn -B test -Dtest='PrivateDocument*Test'
  ```
- Report security vulnerabilities as described in `.github/security.md`.

## Commits and pull requests

- Use Conventional Commits with an English summary, for example `feat(item): add shop-style product catalog example`, `fix(sample): correct row numbers in the list No column`, `test(mvc): create MockMvc per test`. Older commits use Korean summaries; write new ones in English.
- Fill in every section of `.github/pull_request_template.md`: reason for the change, modified source, JUnit and manual testing, test browsers, and screenshots.
- When you change a screen, update the screen and URL tables in `README.md` as well.
