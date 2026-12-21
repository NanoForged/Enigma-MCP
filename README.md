# Enigma

A tool for deobfuscation of Java bytecode. Forked from <https://bitbucket.org/cuchaz/enigma>, copyright Jeff Martin.

## License

Enigma is distributed under the [LGPL-3.0](LICENSE).

Enigma includes the following open-source libraries:

- [Vineflower](https://github.com/Vineflower/vineflower) (Apache-2.0)
- A [modified version](https://github.com/FabricMC/cfr) of [CFR](https://github.com/leibnitz27/cfr) (MIT)
- A [modified version](https://github.com/FabricMC/procyon) of [Procyon](https://bitbucket.org/mstrobel/procyon) (Apache-2.0)
- [SyntaxPane](https://github.com/Sciss/SyntaxPane) (Apache-2.0)
- [FlatLaf](https://github.com/JFormDesigner/FlatLaf) (Apache-2.0)
- [jopt-simple](https://github.com/jopt-simple/jopt-simple) (MIT)
- [ASM](https://asm.ow2.io/) (BSD-3-Clause)

## Usage

The NanoForged fork publishes `enigma`, `enigma-server`, `enigma-swing`, `enigma-cli` and
`enigma-mcp` under the Maven group `io.github.nanoforged.enigma`. All modules use
`enigma_version` from `gradle.properties`. To use a local revision with Paragon, match
the version in its `alphacore/gradle/libs.versions.toml` and run the following with JDK 21.

```sh
./gradlew build publishToMavenLocal
```

The Swing, CLI and MCP modules also produce standalone JARs with the `all` classifier.

### Launching the GUI

`./gradlew :enigma-swing:run`

### On the command line

`./gradlew :enigma-cli:run`
