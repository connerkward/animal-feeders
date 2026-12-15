# Modrinth listing: Animal Feeders

Field values for the project and version forms (the upload script reads `publish.json`).

## Project
- Title: Animal Feeders
- Slug: `animal-feeders`
- Summary: Wooden feeder troughs for every wood. Fill one with feed and nearby animals walk over, eat and breed; babies grow up faster.
- Categories: mobs, game-mechanics
- Environment: client_side required, server_side required
- License: MIT
- Source and issues: https://github.com/connerkward/animal-feeders (proposed, not created)
- Icon: `publish/icon-512.png`

## Version form
- Version `1.0.0`; name `Animal Feeders 1.0.0`; type: release
- Loader NeoForge; game version 1.21.1
- File: `animalfeeders-neoforge-1.21.1-1.0.0.jar`
- Dependencies: none

## Description (markdown body)

**Animal Feeders** adds wooden feeder troughs for every vanilla wood type. Fill one with food and the animals around it walk over, eat, and breed. Babies can eat too and grow up sooner.

**Needs NeoForge 1.21.1 on both client and server.** No other dependencies.

### Feeders
- 11 feeders, one per wood: oak, spruce, birch, jungle, acacia, dark oak, mangrove, cherry, bamboo, crimson and warped. Craft one from three planks over two sticks.
- Place two side by side facing the same way and they join into one double trough with more room, like a chest. Break one half and the other turns single again, keeping its food.
- Fences, walls and panes connect to a feeder, so it fits into a fenceline. Hoppers can fill it (configurable) and a comparator reads how full it is.

### Feeding and breeding
- Adults of the same species that are ready to breed walk to the feeder, eat one item each, and breed the vanilla way. Babies eat one item and grow faster.
- Tamed animals and bees are never fed.
- Anything edible works as feed, plus the item tag `tradewind_animal_feeders:animal_feed` (seeds, crops, hay, flowers and more).

### Per-feeder settings
Open the feeder and press Settings: switch it on or off, choose whether it breeds adults or feeds babies (and how fast they grow), set a custom reach from 1 to 32 blocks, pick which species it serves (including modded animals by id), set a breeding limit per day or in total, and rename it. Show Range outlines the reach for 10 seconds.

### Config
`config/tradewind_animal_feeders-common.toml`: feeding radius, check interval, animals per cycle, breeding on/off, hopper input and extraction, line of sight, particles and sounds.

### Worlds from earlier builds
Feeders from pre-release builds (id `animalfeederplus`) are converted automatically.

Inspired by Animal Feeder+ by Apricats; no code or assets from it.
