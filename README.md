# Animal Feeders

Wooden feeder troughs for NeoForge 1.21.1. Fill one with food and the animals around it walk over, eat, and breed;
babies can eat too and grow up sooner. Mod id `animalfeeders`, MIT licensed.

Inspired by Animal Feeder+ by Apricats; no code or assets from it.

## Behaviour

- One feeder per vanilla wood (oak, spruce, birch, jungle, acacia, dark oak, mangrove, cherry, bamboo, crimson, warped).
  Recipe: three planks over two sticks. A one-block trough that joins like a vanilla chest: place a second one beside it
  facing the same way (not sneaking) and they become one double trough; break either half and the other turns single
  again, keeping the food and settings. A double is ONE feeder (the left half owns the 9 food slots, max 576 items).
  Fences, walls and panes connect to it and mobs treat it as a fence. Hoppers in (config), comparator = fill, fill level
  0-3 shown in the model.
- Every `checkIntervalTicks` (40) a feeder looks at animals within `range` blocks. Up to 4 animals at a time get an
  eating spot (in front of / behind the trough) and walk there, but only if a path reaches it. Adults are taken only in
  same-species pairs that are ready to breed and have food; at the trough each eats one item and is put in love, and
  vanilla breeding takes over. Babies, if baby feeding is on, eat one item and grow by the vanilla hand-feed amount x1/x2/x4.
  Tamed animals and bees are never fed.
- Per feeder (Settings screen): on/off, breed adults, feed babies + growth speed, custom reach 1-32, species list
  (all, or a chosen list incl. typed modded ids), breeding limit (none / per day / total until reset, 1-999), name
  (click the title). "Show Range" outlines the reach with particles for 10 s.
- Feed is any edible item plus the item tag `tradewind_animal_feeders:animal_feed` (seeds, crops, hay, flowers, ...). Block tag
  `tradewind_animal_feeders:animal_feeders` lists the feeders.
- Global config `config/tradewind_animal_feeders-common.toml`: `feedingRadius` 6, `checkIntervalTicks` 40,
  `maximumAnimalsPerCycle` 2, `enableBreeding`, `allowHopperInput`, `allowHopperExtraction`, `requireLineOfSight`,
  `showParticles`, `playSounds`.

## Old worlds

Builds before 1.0.0 used the id `animalfeederplus`. Every old block, item, block entity and menu id is registered as an
alias of the matching `animalfeeders` id (`LegacyIds`), so existing feeders keep working.

## Build

```bash
JAVA_HOME=~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home ./gradlew build   # -> build/libs/animalfeeders-neoforge-1.21.1-1.0.0.jar
python3 tools/gen_assets.py   # regenerate models/recipes/loot/tags/lang after changing woods or geometry
```

Models are our own trough geometry using vanilla plank and hay textures by id. `tools/model-viewer/` is a browser preview.

## License

MIT, see `LICENSE`.
