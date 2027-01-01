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

## Writing maintainable code

- Follow the structure and naming conventions of nearby code.
- Use descriptive names and straightforward control flow.
- Choose the simplest implementation that handles the supported behavior.
  Reuse existing types and utilities where they fit.
- Avoid speculative abstractions, unnecessary wrappers and checks for
  states that the surrounding code already rules out.
- Keep unrelated refactoring and formatting out of the diff.
- Remove temporary debugging code, obsolete implementations and
  commented-out code before submission.
- Do not silently discard exceptions or add fallbacks that hide errors.

## Comments and documentation

- Explain decisions that the code alone cannot communicate. Document
  protocol quirks and compatibility constraints that future changes
  must preserve.
- Keep comments concise and consistent with nearby code. Skip comments
  that repeat the code, narrate each step or describe the development process.
- Avoid Javadoc that only repeats a method name or signature.

## Mapping tools

Mapping data lives in `src/main/resources/assets/viabedrock/data/`.
Check `Data Asset Sources.md` for the source of each dataset.
For version updates, follow `Update Process.md`.

- Run `./gradlew tasks --group="viabedrock tools"` to list the tools in `src/tool/`.
- Run `./gradlew reportMappingGaps` to find missing mappings.
- Run `./gradlew validateMappings` after edits to load the data as a connection does.

## Verification

- Check assumptions against the supported Bedrock version. Use protocol
  documentation or reproducible observations from that version.
- When possible, reproduce the reported issue before fixing it.
  Check related behavior that the change could break.
- Report which checks passed, which failed and what remains untested.
  Distinguish observed results from assumptions.

### Gameplay verification

Test gameplay changes in game before marking the pull request ready for review.

For a local ViaProxy test, install the plugin JAR from `viaproxy/build/libs/`
in ViaProxy's `plugins/` directory. Restart ViaProxy and connect a Java client
to a Bedrock server through the proxy.

Repeat the same steps before and after the change. Record the client and
server versions, the steps, the expected result, and what happened.

## Visual evidence

- For every player-visible change, include before-and-after screenshots
  or short videos in the pull request description.
- Label each capture. Use the same game versions, world, settings, camera
  position and reproduction steps for both captures.
- When demonstrating Bedrock parity, include a native Bedrock capture
  for comparison.
- Use actual gameplay captures. Do not use mockups, generated images or
  terminal screenshots as evidence of gameplay behavior.
- For changes without a visible effect, provide reproducible verification
  steps and observed results instead.
- Keep the pull request in draft until the required evidence is available.

## Source references

- Support claims about Minecraft behavior with primary sources whenever
  possible.
- For Java Edition, use [mcsrc.dev](https://mcsrc.dev/) to link to the
  relevant code in the applicable Minecraft version.
- For Bedrock Edition, cite protocol documentation, versioned schemas or
  reproducible in-game observations.
- Place references next to the claims they support in pull request
  descriptions, review comments and issue discussions.
- Include source links in code comments when they explain non-obvious
  behavior or compatibility requirements.
- Verify that each link supports the claim. Never invent references.
  If you cite a different version, explain why it applies.

## Pull requests and reviews

- Focus each pull request on one independently reviewable change.
- Read the complete diff before submission. Briefly describe the problem,
  the solution and how you verified it.
- Check findings against the current revision and read existing comments
  before posting. Avoid repeating another reviewer's feedback.
- Group related findings. Lead with the impact on users and distinguish
  blocking issues from optional suggestions.
- Keep review comments short and specific. Include the input that triggers
  the problem and the expected and actual results when available.
- Investigate reviewer feedback before defending an implementation.

## AI-assisted contributions

AI-assisted contributions are welcome. Contributors remain responsible
for understanding, reviewing and verifying their changes.

- Briefly disclose which AI tools contributed substantially and what they did.
- Open AI-generated pull requests as drafts. Keep them in draft until
  the contributor has reviewed the changes and verified the result.
- Get explicit authorization before posting comments or reviews on a
  contributor's behalf. Clearly label automated responses.
- Never present generated text as the contributor's own words or claim
  they tested, reviewed or approved something without confirmation.
