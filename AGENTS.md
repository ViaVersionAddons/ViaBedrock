# ViaBedrock contributor guide

ViaBedrock lets Java Edition clients connect to Bedrock Edition servers.

## Project layout

Start in `src/main/java/net/raphimc/viabedrock/protocol/`. Use
`BedrockProtocol.registerPackets()` to find the handler for a packet.

- `packet/` handles incoming and outgoing packets.
- `types/` reads and writes Bedrock data types.
- `rewriter/` translates data between editions.
- `storage/` holds state for each connection.

The root project builds the protocol library. The `viaproxy/` subproject
builds the ViaProxy plugin.

## Build and checks

Run the Gradle wrapper from the repository root. CI runs Gradle on JDK 25.
The project uses a Java 17 toolchain.

- Run `./gradlew checkstyleMain` to check the main Java sources.
- Run `./gradlew build --stacktrace` to reproduce the CI build.

## Java conventions

Follow `.editorconfig` and use four spaces for Java indentation.
Copy the license header from a neighboring Java file. Checkstyle checks
the header against `config/checkstyle/java.header`.

## Mapping tools

Mapping data lives in `src/main/resources/assets/viabedrock/data/`.
Check `Data Asset Sources.md` for the source of each dataset.
For version updates, follow `Update Process.md`.

- Run `./gradlew tasks --group="viabedrock tools"` to list the tools in `src/tool/`.
- Run `./gradlew reportMappingGaps` to find missing mappings.
- Run `./gradlew validateMappings` after edits to load the data as a connection does.

## Gameplay verification

For a local ViaProxy test, install the plugin JAR from `viaproxy/build/libs/`
in ViaProxy's `plugins/` directory. Restart ViaProxy and connect a Java client
to a Bedrock server through the proxy.

Repeat the same steps before and after the change. Record the client and
server versions, the steps, the expected result, and what happened.
If you cannot run the test, state what remains unverified.
