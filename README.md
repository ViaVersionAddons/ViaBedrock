# ViaBedrock

ViaVersion addon to add support for Minecraft: Bedrock Edition servers.

ViaBedrock aims to be as compatible and accurate as possible with the Minecraft: Bedrock Edition protocol.

## Usage

**ViaBedrock is in very early stages of development and NOT intended for regular use yet.**

**Do not report any bugs yet. There are still a lot of things which are not implemented yet.**

If you want to talk about ViaBedrock or learn more about it you can join my [Discord](https://raphimc.net/discord).

### ViaProxy plugin

1. Install the latest [ViaProxy dev build](https://ci.viaversion.com/view/Platforms/job/ViaProxy/).
2. Download the **ViaBedrock ViaProxy** plugin from [Jenkins](https://build.lenni0451.net/job/ViaBedrock/lastSuccessfulBuild/) or select **ViaBedrock ViaProxy** from a successful [GitHub Actions build](https://github.com/RaphiMC/ViaBedrock/actions/workflows/build.yml). Move `ViaBedrock-ViaProxy-<version>.jar` into ViaProxy's `plugins` directory and restart ViaProxy.
3. For authenticated play, click **Bedrock Account** in the **Accounts** tab and follow the Microsoft sign-in prompt. Select the account and choose account authentication in **General**. If you use the CLI, run `bedrocklogin`, then `account list` and `account select <index>`.
   Use `bedrocklogin cancel` to cancel a pending sign-in.
4. In **General**, select the Bedrock version, enter the server address, start the proxy and connect your Java client to its listening address. For Realms, select a Bedrock account and use the **Bedrock Realms** tab to join a world.

**Update both ViaProxy and the ViaBedrock plugin regularly** to get the latest bug fixes and support for new Minecraft versions.

### Fabric mod (Clientside)

1. Install [ViaFabricPlus](https://modrinth.com/mod/viafabricplus) 5.2.1 or newer and the [ViaFabricPlus Bedrock](https://modrinth.com/mod/viafabricplus-bedrock) addon.
2. Select the Bedrock version in the ViaFabricPlus screen.
3. Optionally, log in under `Settings > Bedrock > Account for Bedrock Edition`. This is needed for online mode servers, `Bedrock Realms` and `Bedrock Friends`.

The following server addresses are supported:

| Address                                | Signaling                     |
|----------------------------------------|-------------------------------|
| `host[:port]`                          | HTTP, default port 19132      |
| `nethernet-lan://host[:port]`          | LAN, default port 7551        |
| `nethernet-xbox://network-id`          | Xbox WebSocket, needs account |
| `nethernet-xbox-json-rpc://network-id` | Xbox JSON-RPC, needs account  |

## Features

Here is an overview of the current and planned features in ViaBedrock.

- [x] Pinging
- [x] Joining
- [x] Xbox Live Auth
- [x] Chat / Commands
- [x] Chunks
- [x] Chunk caching
- [x] Block updates
- [x] Block entities
- [x] Biomes
- [x] Player spawning
- [x] Entity spawning
- [x] Entity interactions
- [x] Basic entity metadata translation
- [x] Entity attributes
- [x] Basic entity mounting
- [x] Player abilities
- [x] Movement
- [ ] Client-Authoritative Inventory
- [ ] Server-Authoritative Inventory
- [x] Basic item data translation
- [x] Basic block breaking
- [x] Basic block placing
- [x] Basic item use
- [x] Respawning and dimension switching
- [x] Form GUIs
- [x] Scoreboard
- [x] Titles
- [x] Bossbar
- [x] Player list
- [x] Command suggestions
- [x] Sounds (No mob sounds yet)
- [x] Particles
- [x] Basic resource pack conversion (Contributions are welcome)

## Optional clientside mods

Below is a list of mods which can be used in combination with ViaBedrock to enhance certain aspects, which would not be possible without client modification:

- [ViaBedrockUtility](https://github.com/Oryxel/ViaBedrockUtility): Adds support for some custom player skins and improves custom entity rendering
- [BedrockSkinUtility](https://github.com/Camotoy/BedrockSkinUtility): Adds support for some custom player skins

## Useful resources

ViaBedrock would not have been possible without the following projects:

- [ViaVersion](https://github.com/ViaVersion/ViaVersion): Provides the base for translating packets
- [CloudburstMC Protocol](https://github.com/CloudburstMC/Protocol): Documentation of the Bedrock Edition protocol
- [PMMP BedrockProtocol](https://github.com/pmmp/BedrockProtocol): Documentation of the Bedrock Edition protocol
- [Mojang Protocol Docs](https://github.com/Mojang/bedrock-protocol-docs): Documentation of the Bedrock Edition protocol
- [CloudburstMC Protocol Docs](https://github.com/CloudburstMC/protocol-docs): Documentation of the Bedrock Edition protocol
- [wiki.vg](https://minecraft.wiki/w/Minecraft_Wiki:Projects/wiki.vg_merge/Bedrock_Protocol): Documentation of the Bedrock Edition protocol
- [mcrputil](https://github.com/valaphee/mcrputil): Documentation of Bedrock Edition resource pack encryption
- [wiki.bedrock.dev](https://wiki.bedrock.dev): Documentation of various technical aspects of Bedrock Edition

Additionally ViaBedrock uses assets and data dumps from other projects: See the `Data Asset Sources.md` file for more information.
