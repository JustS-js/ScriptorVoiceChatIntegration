# Scriptor Voice Chat Integration

Cast [Scriptor Magicae](https://modrinth.com/mod/scriptor-magicae) spells by saying them out loud in [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat).

![scriptor-voice-casting.gif](scriptor-voice-casting.gif)

The server listens to a player's voice, recognizes speech offline with [Vosk](https://alphacephei.com/vosk/), finds the closest spell in the world's dictionary and casts it the same way as typing it in chat. Costs, cooldowns and everything else work as usual.

Minecraft 1.21.1, Fabric.

## Requirements

- Fabric Loader 0.20.1+, Fabric API
- Scriptor Magicae 2.0.14+
- Simple Voice Chat 2.6.24+
- Java 21

The mod only needs to be on the server. Players just need Simple Voice Chat.

## Installation

1. Put the jar into the server's `mods` folder.
2. Download a Vosk model for your language from https://alphacephei.com/vosk/models and unzip it into `config/scriptor_voice/`. The small models are enough:
   - English: `vosk-model-small-en-us-0.15`
   - Russian: `vosk-model-small-ru-0.22`
3. Start the server once. It creates `config/scriptor_voice.json`.
4. Set `language` in the config (`en` or `ru`) and restart.
5. Run `/scriptorvoice status`. If it says the model is not loaded, check the server log.

One server uses one language. If your spell words are written in Cyrillic, use `ru`.

## When the server listens

The server doesn't listen all the time, only when a trigger is active:

| Trigger   | Meaning |
|-----------|---------|
| `focus`   | the player holds an item from the `#scriptor_voice:voice_focus` tag in either hand |
| `sneak`   | the player is sneaking |
| `whisper` | the player is whispering in voice chat |
| `always`  | always |

By default only `focus` is on. **The `voice_focus` tag is empty out of the box**, so add your item with a datapack, for example `data/scriptor_voice/tags/item/voice_focus.json`:

```json
{
  "values": ["minecraft:amethyst_shard"]
}
```

Players can pick their own triggers from the ones the server allows (`playerTriggers` in the config):

```
/scriptorvoice triggers                show current triggers
/scriptorvoice triggers add sneak
/scriptorvoice triggers remove whisper
/scriptorvoice triggers set focus sneak
/scriptorvoice triggers off            turn voice casting off for yourself
/scriptorvoice triggers reset          back to the server default
```

Set `playerTriggers` to `[]` to turn this off.

## Admin commands

Need permission level 2.

- `/scriptorvoice status` — whether the model is loaded, how many players are being listened to, the recognition queue.
- `/scriptorvoice known` — spell words you know (see below).
- `/scriptorvoice match <text>` — which spell the text would be recognized as. Handy for testing without a microphone.

## Config

`config/scriptor_voice.json`. Most useful options:

| Option | Default | What it does |
|--------|---------|--------------|
| `language` | `en` | phonetic profile and model to use |
| `vosk.models` | small en/ru models | path to the model for each language |
| `triggers` | `["HOLDING_FOCUS"]` | default triggers |
| `playerTriggers` | focus, sneak, whisper | triggers players may choose |
| `knownWords` | `PREFER` | `OFF` – match against the whole dictionary; `PREFER` – favour words the player knows; `ONLY` – only words the player knows |
| `knownWordSources` | all | where known words come from: `SCRIPTIONARY` (scriptionary in inventory), `OBSERVATIONS` (player's observations), `SPELLBOOKS` (Scriptor books in inventory) |
| `actionBar` | `SHOW` | what to show the player: `EMPTY` – nothing, `SHOW` – the spell or what was heard, `DEBUG` – what was heard, the match and its error |
| `muteVoice` | `NONE` | what happens to voice chat for players under Scriptor's mute effect: `NONE`, `SILENT` or `MUFFLED` |
| `workerThreads` | `2` | recognition threads |
| `silenceMs` | `400` | pause that ends a phrase |
| `maxUtteranceMs` | `12000` | longest phrase |

The `matcher` section controls how loosely speech is matched to spells. Leave it alone unless spells are missed or cast by mistake; `/scriptorvoice match` helps to tune it.

Phonetic profiles are created in `config/scriptor_voice/languages/` on first start and can be edited there.

## Performance

Recognition runs on the server CPU. On a 2-core machine with the small Russian model it handled about 6 people speaking at once. The model takes around 220 MB of RAM plus about 30 MB for each player who is talking.

## Building

```
./gradlew build
```

The jar ends up in `build/libs/`.

## License

CC0 1.0. See [LICENSE](LICENSE).
