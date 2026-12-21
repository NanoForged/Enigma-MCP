# Enigma-MCP

NanoForged’s fork of Enigma provides a desktop editor, CLI and [MCP server](enigma-mcp/README.md) for Java bytecode mappings. It preserves full JVM names such as `example/Host$Member` when the input JAR stores that class under a flat ID such as `p/class_35`.

## Build and run

Use JDK 21 from the repository root. On Windows, replace `./gradlew` with `.\gradlew.bat`.

```sh
./gradlew build
./gradlew :enigma-swing:run
```

The Swing, CLI and MCP builds produce standalone `-all.jar` files under each module’s `build/libs/`. Replace `input.jar` and `mappings/` below with the matching input JAR and Enigma directory.

```sh
java -jar enigma-swing/build/libs/enigma-swing-4.0.2-nf.1-all.jar --jar input.jar --mappings mappings/
java -jar enigma-cli/build/libs/enigma-cli-4.0.2-nf.1-all.jar convert-mappings enigma mappings/ tinyv2:intermediary:named output.tiny
java -jar enigma-mcp/build/libs/enigma-mcp-4.0.2-nf.1-all.jar --jar input.jar --mapping mappings/ --mapping-format ENIGMA_DIRECTORY
```

The CLI replaces the destination on conversion. Choose a new output path. The MCP command starts a stdio server for a client to connect to.

## Gradle dependencies

All five modules use the group `io.github.nanoforged.enigma` and the version in [gradle.properties](gradle.properties).

| Module | Use |
| --- | --- |
| `enigma` | Index JARs and read, edit or export mappings |
| `enigma-swing` | Run the desktop editor |
| `enigma-cli` | Convert or check mappings from the command line |
| `enigma-mcp` | Connect an MCP client over stdio or HTTP |
| `enigma-server` | Host an Enigma collaboration session |

For local development, run `./gradlew publishToMavenLocal` and add `mavenLocal()` to the consuming build. Paragon pins the version in `alphacore/gradle/libs.versions.toml`.

## Publishing

Update `enigma_version` and run the [Release workflow](.github/workflows/release.yml). It builds and tests all modules before publishing. The version suffix selects NanoForged’s snapshots or releases repository.

| GitHub Actions secret | Value |
| --- | --- |
| `MAVEN_USERNAME` | Reposilite token name |
| `MAVEN_PASSWORD` | Secret issued for that token |
| `MAVEN_URL` | Optional override for the full repository URL |

The token needs write access to the target repository’s `io/github/nanoforged/enigma/` path. The release job checks authentication before uploading the first module.

## Project history and license

This fork builds on [ZZZank/Enigma-MCP](https://github.com/ZZZank/Enigma-MCP) and [FabricMC/Enigma](https://github.com/FabricMC/Enigma). Original Enigma copyright Jeff Martin.

Enigma is distributed under the [LGPL-3.0](LICENSE).

Enigma includes the following open-source libraries:

- [Vineflower](https://github.com/Vineflower/vineflower) (Apache-2.0)
- A [modified version](https://github.com/FabricMC/cfr) of [CFR](https://github.com/leibnitz27/cfr) (MIT)
- A [modified version](https://github.com/FabricMC/procyon) of [Procyon](https://bitbucket.org/mstrobel/procyon) (Apache-2.0)
- [SyntaxPane](https://github.com/Sciss/SyntaxPane) (Apache-2.0)
- [FlatLaf](https://github.com/JFormDesigner/FlatLaf) (Apache-2.0)
- [jopt-simple](https://github.com/jopt-simple/jopt-simple) (MIT)
- [ASM](https://asm.ow2.io/) (BSD-3-Clause)
