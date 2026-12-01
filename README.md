<img width="1024" height="586" alt="minecraft_title" src="https://github.com/user-attachments/assets/7ea5d738-c5f0-4a5d-9e7a-2ade941b95dc" />

# Villager Guard Guns :3

A Forge 1.20.1(check the other branch) and NeoForge 1.21.1 mod that gives Guard Villagers guards TaCZ guns, ammunition, and gun AI.

## What this adds

* Guards spawn with guns from a configurable weighted pool, including custom TaCZ gun packs.
* A dedicated ammo-box slot in the guard inventory.
* `NORMAL`, `INFINITEMAGS`, and `INFINITEAMMO` ammo modes.
* Guards refill and exchange ammo at nearby TaCZ ammo storages.
* Weapon-aware combat AI: preferred engagement ranges, strafing, tactical reloads, cover, and melee fallback.
* Configurable squads with rolled sizes, optional tight formation and focus fire.
* Per-gun-type and per-gun accuracy and engagement-range multipliers.
* Optional friendly-fire protection for guards, villagers, iron golems, allies, owners, and Hero of the Village players.

## Requirements

* Minecraft 1.21.1
* NeoForge 21.1.x
* [Timeless and Classics Zero (TaCZ)](https://modrinth.com/mod/timeless-and-classics-zero) 1.2.0+
* [Guard Villagers](https://modrinth.com/mod/guard-villagers) 2.4.12+
* [Cloth Config API](https://modrinth.com/mod/cloth-config) (optional, adds the in-game settings screen)

## Config

The config file is (`guardsgun-common.toml`). If you are updating from a build that used `guardsgun-server.toml`, copy those values into the new file once.

With Cloth Config installed, the settings can be edited in-game (Mods → GuardsGun → Config).

| Key                         | Description                                                                                                                                                                                            |
|-----------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `enableGuns`                | Master switch. `false` disables the mod's gun behavior.                                                                                                                                                |
| `gunSpawnChance`            | Chance, in percent (0-100, default `100`), that a guard spawns with a gun. Rolled once per guard; `0` means guards never spawn with guns but still use guns players give them.                         |
| `weaponWeights`             | Weighted gun pool, e.g. `"tacz:ak47=50"`. Chance = weight / total weight. In-game this is edited with an icon picker: select a gun, enter a weight, add it.                                            |
| `ammoMode`                  | `NORMAL` (finite reserve, default), `INFINITEMAGS` (infinite reserve), or `INFINITEAMMO` (magazine never empties).                                                                                     |
| `ammoFillPercent`           | How full the spawn ammo box is, 0-100.                                                                                                                                                                 |
| `ammoBoxLevel`              | Ammo box tier: 0 = iron, 1 = gold, 2 = diamond.                                                                                                                                                        |
| `refillAmmo`                | Whether guards refill/exchange ammo at storage blocks.                                                                                                                                                 |
| `refillThresholdPercent`    | Box fill percentage at which a guard starts looking for a storage.                                                                                                                                     |
| `refillAtNight`             | Whether refill/exchange is allowed at night. Default `true`.                                                                                                                                           |
| `refillCooldownSeconds`     | Retry cooldown when no storage can serve the guard.                                                                                                                                                    |
| `smartAi`                   | Default `true`. Weapon-aware combat AI: preferred ranges, strafing, tactical reloads, cover, and squad focus fire. `false` restores the old 20-block behavior.                                         |
| `squadRoles`                | Default `true`. Enables Vanguard/Line/Overwatch role behavior. `false` treats every guard as Line.                                                                                                     |
| `squadRoleOverrides`        | Per-type or per-gun role, e.g. `"sniper=overwatch"` or `"tacz:type_81=vanguard"`. Per-gun entries take priority. Roles: `vanguard`, `line`, `overwatch`. In-game role editor available.                |
| `squadRadius`               | Radius used to group armed guards into squads. Default `24`, range 4-64. Smaller values create more, smaller squads.                                                                                   |
| `squadSizeMin`              | Minimum rolled maximum squad size. Default `3`.                                                                                                                                                        |
| `squadSizeMax`              | Maximum rolled maximum squad size. Default `6`. Clamped to at least `squadSizeMin`.                                                                                                                    |
| `squadMoveTogether`         | Default `true`. Squad members keep a tight formation and strafe together. `false` spreads them out for multiple tasks.                                                                                 |
| `defaultRangeMultiplier`    | Fallback engagement-range multiplier. Default `1.0`; `1.0` uses the range derived from the gun's damage falloff.                                                                                       |
| `rangeOverrides`            | Per-type or per-gun engagement-range multiplier, e.g. `"sniper=1.2"` or `"tacz:type_81=0.8"`. Per-gun entries take priority. `1.0` = derived range, `>1` keeps guards farther, `<1` keeps them closer. |
| `avoidFriendlyFire`         | Default `true`. Guards hold fire or reposition instead of shooting through allies.                                                                                                                     |
| `defaultAccuracyMultiplier` | Global inaccuracy multiplier. >1 is worse aim, <1 is better.                                                                                                                                           |
| `accuracyOverrides`         | Per-type or per-gun inaccuracy, e.g. `"sniper=0.4"` or `"tacz:type_81=0.5"`. Per-gun entries take priority. In-game type cells and icon picker available.                                              |
| `friendlyFire`              | Default `true`. Prevents guards from damaging Guard Villagers' protected mobs, team allies, their owner, and Hero of the Village players. Set `false` to allow friendly fire.                          |

The friendly-fire protected mobs come from Guard Villagers' `"Mobs that guards actively protect when they get hurt"` list. Add custom villagers or allies there if you use modded villages.

`friendlyFire` prevents damage after a shot; `avoidFriendlyFire` prevents guards from firing through allies in the first place.


## Building

```powershell
.\gradlew.bat build
```

The jar is written to `build/libs/guardsgun-neoforge-<version>.jar`.

## Credits

TaCZ dev team for TaCZ, the Guard Villagers devs, and the creator of Pillager's Gun for the original idea.
The reason i made this mod is bc pillager gun mod port didn't allowed guard to use guns, then I remembered, hey i can Code in java then made this mod due that XD

## License

All Rights Reserved. Copyright (c) 2026 B.Alex. See [LICENSE](LICENSE).
