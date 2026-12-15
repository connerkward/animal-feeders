# Manual release checklist: Animal Feeders 1.0.0 (NeoForge 1.21.1)

Version comes from `gradle.properties` (`mod_version`). Build with JDK 21: `./gradlew build` -> `build/libs/animalfeeders-neoforge-1.21.1-1.0.0.jar` (contains LICENSE).

## Before upload (Conner's OK per mod first)
1. `python3 tools/publish/export.py animal-feeders` and `python3 tools/publish/publish.py animal-feeders --dry-run` clean.
2. Boot test: client + server load, place and fill a feeder, an old-id world (animalfeederplus:*) loads its feeders through the aliases.
3. Public repo `connerkward/animal-feeders` exists (sanitized export).
4. Gallery shots into `publish/gallery/` and listed in `publish.json` (currently empty).
5. Slug recheck: `GET https://api.modrinth.com/v2/project/animal-feeders` must be 404; CurseForge page by browser.

## Modrinth / CurseForge
Field values in `MODRINTH.md` / `CURSEFORGE.md`. Required on both sides (blocks, block entity, menu).

## After publish
Put live URLs in README and `neoforge.mods.toml` displayURL.
