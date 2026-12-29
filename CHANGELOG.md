# Change Log

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](http://keepachangelog.com/)
and this project adheres to [Semantic Versioning](http://semver.org/).

## jdbld [1.2.1] - 2026-12-29

### Changed

  * Adopt the canonical name `llms.txt` for the agent usage guide,
    renamed from `jdbld-agents.md`, and add a pointer page to the
    website
    ([1dc2740](https://github.com/mnlipp/JDrupes-Builder/commit/1dc2740))

  * Expand the agent usage guide with the pattern-scoped command
    syntax, CLI flags, and bootstrap details
    ([6a4b6e5](https://github.com/mnlipp/JDrupes-Builder/commit/6a4b6e5),
    [494c799](https://github.com/mnlipp/JDrupes-Builder/commit/494c799))

### Fixed

  * Fix duplicate classpath entries for merged test projects
    ([f046aaa](https://github.com/mnlipp/JDrupes-Builder/commit/f046aaa))

## jdbld [1.2.0] - 2026-12-21

### Added

  * Download the sources JAR alongside the main JAR in the `jdbld`
    bootstrap script and link it into the project's `lib` directory
    ([2bd7ef3](https://github.com/mnlipp/JDrupes-Builder/commit/2bd7ef3))

  * Add the `JUnitRemoteRunner` provider, which runs JUnit tests in a
    forked remote JVM
    ([0a72ca4](https://github.com/mnlipp/JDrupes-Builder/commit/0a72ca4),
    [820ae9c](https://github.com/mnlipp/JDrupes-Builder/commit/820ae9c),
    [8f11776](https://github.com/mnlipp/JDrupes-Builder/commit/8f11776),
    [1e8951a](https://github.com/mnlipp/JDrupes-Builder/commit/1e8951a))

  * Allow specifying additional VM arguments for the JVM executed by
    `JavaExecutor` and starting that JVM in debug mode with the
    `javaExecutor.debug` property
    ([0cd508e](https://github.com/mnlipp/JDrupes-Builder/commit/0cd508e))

### Fixed

  * Fix picking up the logging configuration by resolving it relative
    to the build root
    ([947854c](https://github.com/mnlipp/JDrupes-Builder/commit/947854c))

## checkstyle [0.1.1] - 2026-12-18

### Fixed

  * Check the project and provider when comparing checkstyle and PMD
    results for equality
    ([965aa9f](https://github.com/mnlipp/JDrupes-Builder/commit/965aa9f))

## pmd [0.2.1] - 2026-12-18

### Fixed

  * Check the project and provider when comparing checkstyle and PMD
    results for equality
    ([965aa9f](https://github.com/mnlipp/JDrupes-Builder/commit/965aa9f))

## bnd [1.1.0] - 2026-12-13

### Added

  * Allow specifying repositories to be used for looking up the previous
    version in the bnd baseliner
    ([4d41c7f](https://github.com/mnlipp/JDrupes-Builder/commit/4d41c7f))

## jdbld [1.1.4] - 2026-11-27

### Added

  * Support for adding extra projects and library JARs to Eclipse launch
    configurations beyond auto-detected dependencies
    ([e51ede2](https://github.com/mnlipp/JDrupes-Builder/commit/e51ede2))

## jdbld [1.1.3] - 2026-11-20

### Fixed

  * Exclude forwarded projects from launch configurations; they are structural
    dependencies only
    ([c203732](https://github.com/mnlipp/JDrupes-Builder/commit/c203732))

## pmd [0.1.0] - 2026-11-05

### Added

  * Add PMD provider
    ([6bdd62b](https://github.com/mnlipp/JDrupes-Builder/commit/6bdd62b))

## checkstyle [0.1.0] - 2026-11-05

### Added

  * Add checkstyle provider
    ([81776d8](https://github.com/mnlipp/JDrupes-Builder/commit/81776d8))

## jdbld [1.1.2] - 2026-11-05

### Changed

  * Optimize Maven dependency resolution
    ([a67b3d7](https://github.com/mnlipp/JDrupes-Builder/commit/a67b3d7),
    [5b07325](https://github.com/mnlipp/JDrupes-Builder/commit/5b07325),
    [365e626](https://github.com/mnlipp/JDrupes-Builder/commit/365e626))

## jdbld [1.1.1] - 2026-11-02

### Fixed

  * Fix problems with writing to (std)out and err
    ([4bf30e1](https://github.com/mnlipp/JDrupes-Builder/commit/4bf30e1))

## jdbld [1.1.0] - 2026-10-28

### Added

  * Support creation and updates of Eclipse launch configurations

### Fixed

  * Fix (top-level) Maven dependency resolution

## jdbld [1.0.0] - 2026-10-13

### Added

  * Initial release
