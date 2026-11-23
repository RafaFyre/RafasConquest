# Brief: Character Creator (Deepwoken-style) for Rafa's Conquest

You are building a character creator screen for Rafa's Conquest, a NeoForge 1.21.1 Minecraft mod (repo: this folder). The user designed it in a brainstorm on 2026-11-22. Everything below is either **settled** (build it as written) or **open** (ask the user, don't choose yourself).

## How to work (project rules, all required)

- **Graph first.** Before your first grep or source read, run `graphify query "<question>"`. Use `graphify path` and `graphify explain` for relationships. After changing code, run `graphify update .`. Put this rule in any subagent prompt that explores code.
- **One stage at a time.** Build one stage, build the jar, swap it into the game instance, and stop so the user can check it in game. Never stack untested stages.
- **"Build" means swap.** Building the jar always includes copying it into the RafasConquest1.21Reterra instance's `mods` folder. Never delete old jars from `build/libs`. Never swap while `javaw` (the game) is running.
- **Go easy on memory.** The PC has crashed from too many Java processes. Keep servers, daemons and test runs few. Never run `gradlew --stop` while the client is running. To stop a dev server, kill only the `runServer` processes.
- **The user owns the design.** Gaps in who, where, how many or what something means go to the user as a question with options. Never fill them with whatever is easiest to code.
- **Git.** Work on your own branch or worktree. The main checkout has the user's uncommitted `city-generation` work: don't touch it, don't stash, don't switch its branch. Commit only when the user asks.
- **Plain words.** The user reads short, plain updates.

## Layout (settled)

Copy Deepwoken's creator screen:
- **Left:** a column of rectangular, slightly spaced tab buttons, one per section.
- **Middle:** the player's own character, standing.
- **Right:** a panel with the selected section's options (a title, a short description, buttons, a "Reroll" button where it fits).
- **Bottom centre:** the character's name, and a "Finalize Character" button under it.

**Tabs, in order:** Race & Body Type, Names, Face, Facial Markings, Ornaments, Starting Weapons, Attunement, Core Attributes, Boons & Flaws, Origins, Echoes.

**Building the screen:** MineColonies (ldtteam/minecolonies, UI library ldtteam/blockui) uses tabbed windows. Copy the pattern of side tabs switching one content panel, but build it as our own vanilla `Screen` the way the mod's other screens are built (`client/CharacterScreen`, `client/CityManagerScreen`). Don't add BlockUI as a dependency.

**The player model:** draw it the way `CityManagerScreen` does (`InventoryScreen.renderEntityInInventory`). Any copy of a player drawn outside the world must go through `Portraits.ownAnimation(copy)`: on the ground, old position equal to the position, and its own UUID. Without it, the instance's Fresh Animations and FA+Player packs make it bob.

## Sections (settled unless marked open)

| Section | Design | Existing code |
|---|---|---|
| Race & Body Type | One of the 7 races, and Masculine or Feminine. The race decides the culture, so it decides name sounds and gear looks. **No body sizes for now**: Pehkui integration comes later. | `people/Race`, `Homeland`, `Culture` (`Person.female`) |
| Names | A given name and a family name rolled from the race's culture. Rerolls are free; the player can also type a name. | `Culture.givenName`, `Culture.familyName` |
| Face | Placeholder overlay textures on the head. | none |
| Facial Markings | Placeholder overlays (warpaint, scars, tattoos). | none |
| Ornaments | Both Epic Knights / Epic Knights Addon decorations and the capes and cloaks (our cloth). Decorations that look too grand for a new character stay locked until later. **Open:** which ones are locked. | `gear/Armoury` (`addonPieces`), the cape cloth, the EK cloak mixin |
| Starting Weapons | Pick Light, Medium or Heavy, and get a starting weapon of that class. **Open:** whether it matches the culture's look and which items. | `PlayerStats.WEAPONS`, `peerage/WeaponSkills`, `gear/Armoury` |
| Attunement | Water, Fire, Wind and Stone (use **Stone**, not Earth). More schools unlock **per world, not per character**, by finding dojos and doing quests. Mantras don't exist yet, so for now the choice is only stored. | `core/Dojos.School` |
| Core Attributes | **13 points** across the six player attributes (Strength, Fortitude, Agility, Intelligence, Willpower, Charisma) **and** the CK3 stats (Diplomacy, Martial, Stewardship, Intrigue, Learning, Prowess). Today attributes can only be set with a command, so this becomes the first normal source. | `peerage/PlayerStats` (`ATTRIBUTES`, `setScore`), `people/Stat` |
| Boons & Flaws | Use the CK3 personality traits (not Deepwoken's). You can never pick both traits of an opposed pair. You start with one trait; each extra boon brings one flaw, up to 3. | `people/Personality` |
| Origins | **The main purpose of the creator.** Location and nation: pick a nation and a place in it. Choices cover the country, organization (sword sanctums), city faction, military rank, city faction rank, title and attributes. **Earl of a small city** is the highest title open at the start; higher titles open only after a dev command (add one under `/pve`). City faction ranks are new: 1 is a recruit, 3 is city level, 4 national, 5 an international faction leader (2 is between 1 and 3). | `people/Organization`, `CityFactions`, `character/Rank`, `peerage/NobleTitle`, `Peerage`, `LandGrants` |
| Echoes | **Leave it empty.** The user will design it later. | none |

## Death: Stained and the Nether (settled; build it separately, after the creator)

- A player who dies becomes **Stained** and goes to the Nether.
- A colosseum stands in the middle of the Nether. Its quest is **waves of mobs**; winning it brings the player back to life.
- The stain clears when the player comes back to life, or after **one in-game year (24 days)**.
- Dying while Stained **wipes** the character. Dying in the Nether wipes the character.
- A wipe is a real death: every system (land, vassals, retinue, succession, faction ranks and so on) handles it as that character dying.
- After a wipe, the player makes a new character in the creator.

## Rules for the whole screen (settled)

- **Rerolls are free.**
- **Server checks every choice.** The client only sends picks. The server validates them all (point totals, opposed traits, unlocked schools, title locks) before saving. The client can't be trusted.
- Keep player data in the player's persisted tag next to `PlayerStats`' settings, which already survives death.

## Open questions (ask the user before the stage that needs them)

1. **The stain outside the Nether:** coming back to life clears the stain. When is a player Stained outside the Nether? For example, can they leave the Nether without winning?
2. **"Small city":** holds are castle, town, city and capital. Is a small city a town, or the smallest city?
3. **The current lord:** every hold already has an NPC lord. When a new player starts as its earl, what happens to that lord?
4. **Rank limits at the start:** are military rank and city faction rank also capped at the start, like titles? If so, at what?
5. **Boons and flaws:** CK3 traits come in pairs, not good and bad. Proposed split: boons Brave, Calm, Content, Diligent, Forgiving, Generous, Gregarious, Honest, Humble, Just, Patient, Trusting, Zealous, Compassionate; their opposites are flaws. Not yet confirmed.
6. **"Up to 3":** does it mean 3 boons with 2 flaws, or 3 extra boons with 3 flaws?
7. **Point caps:** does any stat have a cap at creation? Does a trait's stat bonus count on top of the 13 points?
8. **When the screen opens:** proposed: on first join to a world, with the player frozen and unhurt until Finalize; choices locked after Finalize; an op command reopens it. Not yet confirmed.
9. **Characters and worlds:** the user had two ideas: characters move between worlds (singleplayer and multiplayer), or characters stay in their save. Not chosen. Caution: a character file kept outside the world can be edited by hand, and nations, factions and titles don't exist in another world. If both ideas are kept, a tick box on the world-creation screen (`client/ConquestWorldScreen`) could choose between them.
10. **Locked decorations:** which Epic Knights decorations count as too grand for a start?

## Build order (stop for an in-game check after each)

1. **Screen shell:** the tabs, the player in the middle, an empty right panel, the name and Finalize. The server opens it on first join and keeps the player frozen and unhurt until Finalize. Finalize sends a packet (`net/ConquestNetwork`) and the server saves a "created" flag. Add an op command to reopen the screen.
2. **Race & Body Type, and Names.**
3. **Core Attributes and Starting Weapons.**
4. **Boons & Flaws.**
5. **Origins:** the biggest stage, and it needs open questions 2–4 answered first. It may split into nation and place, then title, then ranks.
6. **Attunement**, stored only.
7. **Face, Facial Markings and Ornaments:** placeholder overlays and decorations, which other players must also see (sync them to nearby clients).
8. **Separately:** the death system (Stained, the Nether colosseum, wipes).

Start with stage 1. Ask the open questions only when the stage that needs them comes up.
