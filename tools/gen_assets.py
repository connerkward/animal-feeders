#!/usr/bin/env python3
"""Generate the mod's JSON resources (models, blockstates, recipes, loot, tags, recipe-unlock advancements, lang).

Run from anywhere:  python3 animal-feeders/tools/gen_assets.py
Outputs are committed; re-run after changing the wood list or the model geometry. Textures are vanilla
(planks + hay side) referenced by id, nothing is copied.
"""
import json
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources"
NS = "tradewind_animal_feeders"

# (registry id, wood name used by vanilla ids, display name)
WOODS = [
    ("oak_feeder", "oak", "Oak"),
    ("spruce_feeder", "spruce", "Spruce"),
    ("birch_feeder", "birch", "Birch"),
    ("jungle_feeder", "jungle", "Jungle"),
    ("acacia_feeder", "acacia", "Acacia"),
    ("dark_oak_feeder", "dark_oak", "Dark Oak"),
    ("mangrove_feeder", "mangrove", "Mangrove"),
    ("cherry_feeder", "cherry", "Cherry"),
    ("bamboo_feeder", "bamboo", "Bamboo"),
    ("crimson_feeder", "crimson", "Crimson"),
    ("warped_feeder", "warped", "Warped"),
]
FOOD_TOP = {1: 8, 2: 10.5, 3: 13}  # food surface height (pixels) per fill level
TYPES = ("single", "left", "right")  # chest-style: a single block, or the two halves of a double


def write(rel, obj):
    p = ROOT / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(obj, indent=2) + "\n")


def cube(frm, to, tex="#planks", name=None, faces=("north", "south", "east", "west", "up", "down")):
    el = {"from": frm, "to": to, "faces": {f: {"texture": tex} for f in faces}}
    if name:
        el = {"name": name, **el}
    return el


def trough_elements(kind):
    """A north-facing feeder block. The long axis runs along X; a LEFT half's outer end is at x=0, a RIGHT half's at
    x=16, a single has both. Outer ends carry a fence-post-sized post (4x16x4, same x/z as a vanilla fence post's
    rails line up with) so a fenceline runs post -> trough -> post. Keep the outline in FeederBlock.outline in step."""
    west = kind in ("single", "left")   # closed end + post at x=0
    east = kind in ("single", "right")  # closed end + post at x=16
    els = [
        cube([0, 3, 2], [16, 5, 14], name="floor"),
        cube([0, 5, 2], [16, 14, 4], name="front wall"),
        cube([0, 5, 12], [16, 14, 14], name="back wall"),
    ]
    if west:
        els += [cube([0, 5, 4], [2, 14, 12], name="west end wall"), cube([0, 0, 6], [4, 16, 10], name="west post")]
    if east:
        els += [cube([14, 5, 4], [16, 14, 12], name="east end wall"), cube([12, 0, 6], [16, 16, 10], name="east post")]
    return els


def food_element(kind, fill):
    x0 = 2 if kind in ("single", "left") else 0
    x1 = 14 if kind in ("single", "right") else 16
    # Only the top shows (the walls are taller than the fullest fill). Its uv skips hay_block_side's red twine rows
    # (v=3 and v=11) so the feed reads as loose straw.
    el = cube([x0, 5, 4], [x1, FOOD_TOP[fill], 12], "#food", name="feed", faces=("up",))
    el["faces"]["up"]["uv"] = [x0, 4, x1, 11]
    return el


def main():
    # Drop stale model files from older layouts (part=left|right) before writing the current set.
    for old in (ROOT / f"assets/{NS}/models/block").glob("*.json"):
        old.unlink()
    for kind in TYPES:
        for fill in range(4):
            els = trough_elements(kind) + ([food_element(kind, fill)] if fill else [])
            write(f"assets/{NS}/models/block/template_{kind}_{fill}.json",
                  {"parent": "minecraft:block/block", "textures": {"particle": "#planks"}, "elements": els})
    write(f"assets/{NS}/models/item/template_feeder.json",
          {"parent": "minecraft:block/block", "textures": {"particle": "#planks"},
           "elements": trough_elements("single") + [food_element("single", 2)]})

    lang = {
        "itemGroup.animalfeeders": "Animal Feeders",
        "container.tradewind_animal_feeders.feeder": "Animal Feeder",
        "tooltip.tradewind_animal_feeders.feeder": "Fill with feed; nearby animals come to eat and breed",
    }
    yrot = {"north": 0, "east": 90, "south": 180, "west": 270}
    for rid, wood, label in WOODS:
        planks = f"minecraft:block/{wood}_planks"
        textures = {"planks": planks, "food": "minecraft:block/hay_block_side"}
        variants = {}
        for part in TYPES:
            for fill in range(4):
                write(f"assets/{NS}/models/block/{rid}_{part}_{fill}.json",
                      {"parent": f"{NS}:block/template_{part}_{fill}", "textures": textures})
                for facing, y in yrot.items():
                    v = {"model": f"{NS}:block/{rid}_{part}_{fill}"}
                    if y:
                        v["y"] = y
                    variants[f"facing={facing},fill_level={fill},type={part}"] = v
        write(f"assets/{NS}/blockstates/{rid}.json", {"variants": variants})
        write(f"assets/{NS}/models/item/{rid}.json", {"parent": f"{NS}:item/template_feeder", "textures": textures})

        write(f"data/{NS}/recipe/{rid}.json", {
            "type": "minecraft:crafting_shaped", "category": "misc",
            "pattern": ["PPP", "S S"],
            "key": {"P": {"item": f"minecraft:{wood}_planks"}, "S": {"item": "minecraft:stick"}},
            "result": {"id": f"{NS}:{rid}", "count": 1},
        })
        write(f"data/{NS}/advancement/recipes/{rid}.json", {
            "parent": "minecraft:recipes/root",
            "criteria": {
                f"has_{wood}_planks": {"trigger": "minecraft:inventory_changed",
                                     "conditions": {"items": [{"items": f"minecraft:{wood}_planks"}]}},
                "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{NS}:{rid}"}},
            },
            "requirements": [[f"has_{wood}_planks", "has_the_recipe"]],
            "rewards": {"recipes": [f"{NS}:{rid}"]},
        })
        # Every feeder block is one item and drops itself (a double is two blocks).
        write(f"data/{NS}/loot_table/blocks/{rid}.json", {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:{rid}"}],
                       "conditions": [{"condition": "minecraft:survives_explosion"}]}],
        })
        lang[f"block.{NS}.{rid}"] = f"{label} Animal Feeder"

    ids = [f"{NS}:{rid}" for rid, _, _ in WOODS]
    # No fences/walls tags: fences connect through sturdy faces and mobs see PathType.FENCE (FeederBlock),
    # like hoofwear's farrier station. Tagging it a fence would also let leads tie to it.
    for tag in ("mineable/axe",):
        write(f"data/minecraft/tags/block/{tag}.json", {"replace": False, "values": ids})
    write(f"data/{NS}/tags/block/animal_feeders.json", {"replace": False, "values": ids})
    write(f"data/{NS}/tags/item/animal_feed.json", {"replace": False, "values": [
        "minecraft:wheat", "minecraft:wheat_seeds", "minecraft:pumpkin_seeds", "minecraft:melon_seeds",
        "minecraft:beetroot_seeds", "minecraft:torchflower_seeds", "minecraft:pitcher_pod", "minecraft:carrot",
        "minecraft:potato", "minecraft:beetroot", "minecraft:golden_carrot", "minecraft:apple",
        "minecraft:golden_apple", "minecraft:sugar", "minecraft:hay_block", "minecraft:dandelion",
        "minecraft:bamboo", "minecraft:sweet_berries", "minecraft:glow_berries", "minecraft:cactus",
    ]})

    lang.update({
        "button.tradewind_animal_feeders.settings": "Settings",
        "button.tradewind_animal_feeders.show_range": "Show Range",
        "button.tradewind_animal_feeders.choose_species": "Choose Animals...",
        "button.tradewind_animal_feeders.apply": "Apply",
        "button.tradewind_animal_feeders.reset": "Zero",
        "button.tradewind_animal_feeders.reset_armed": "0 ✓",
        "button.tradewind_animal_feeders.add": "Add",
        "button.tradewind_animal_feeders.all": "All",
        "button.tradewind_animal_feeders.none": "None",
        "narration.tradewind_animal_feeders.rename": "Feeder name",
        "narration.tradewind_animal_feeders.search": "Filter animals",
        "narration.tradewind_animal_feeders.custom_id": "Add animal by id",
        "hint.tradewind_animal_feeders.search": "Filter...",
        "screen.tradewind_animal_feeders.settings": "Feeder Settings",
        "screen.tradewind_animal_feeders.species": "Animals This Feeder Serves",
        "section.tradewind_animal_feeders.feeding": "Feeding",
        "section.tradewind_animal_feeders.range": "Reach",
        "section.tradewind_animal_feeders.species": "Animals",
        "section.tradewind_animal_feeders.quota": "Breeding limit",
        "option.tradewind_animal_feeders.active": "Feeder: %s",
        "option.tradewind_animal_feeders.breeding": "Breed adults: %s",
        "option.tradewind_animal_feeders.babies": "Feed babies: %s",
        "option.tradewind_animal_feeders.growth": "Baby growth per bite: %s",
        "option.tradewind_animal_feeders.growth.1": "as hand-fed (x1)",
        "option.tradewind_animal_feeders.growth.2": "double (x2)",
        "option.tradewind_animal_feeders.growth.4": "quadruple (x4)",
        "option.tradewind_animal_feeders.range_default": "Reach: server default",
        "option.tradewind_animal_feeders.range_custom": "Reach: custom",
        "option.tradewind_animal_feeders.blocks": "%s blocks",
        "option.tradewind_animal_feeders.species_all": "Any animal",
        "option.tradewind_animal_feeders.species_some": "Chosen: %s",
        "option.tradewind_animal_feeders.quota.none": "No limit",
        "option.tradewind_animal_feeders.quota.daily": "Per day",
        "option.tradewind_animal_feeders.quota.until_reset": "Total",
        "tooltip.tradewind_animal_feeders.show_range": "Outline this feeder's reach on the ground for 10 seconds",
        "tooltip.tradewind_animal_feeders.babies": "Babies eat from the feeder and grow up sooner",
        "tooltip.tradewind_animal_feeders.growth": "How much each item speeds up a baby, relative to hand feeding",
        "tooltip.tradewind_animal_feeders.reset": "Set the breeding counter back to zero when you press Apply",
        "status.tradewind_animal_feeders.food": "Feed: %s/%s",
        "status.tradewind_animal_feeders.active": "Working",
        "status.tradewind_animal_feeders.paused": "Switched off",
        "status.tradewind_animal_feeders.range": "Reach: %s%s",
        "status.tradewind_animal_feeders.species_all": "Animals: any",
        "status.tradewind_animal_feeders.species_some": "Animals: %s",
        "status.tradewind_animal_feeders.breeding": "Breed: %s",
        "status.tradewind_animal_feeders.babies": "Babies: %s",
        "status.tradewind_animal_feeders.quota_none": "Breeding: no limit",
        "status.tradewind_animal_feeders.quota": "Breeding: %s of %s",
        "status.tradewind_animal_feeders.quota_full": "Breeding: limit %s reached",
        "status.tradewind_animal_feeders.type_hint": "Type an id like modid:animal to add it",
        "status.tradewind_animal_feeders.all_on": "Every animal that eats this feed may come",
        "status.tradewind_animal_feeders.none_on": "No animals chosen",
        "status.tradewind_animal_feeders.custom_count": "%s animals chosen",
        "status.tradewind_animal_feeders.bad_id": "Not an id: use modid:animal",
        "status.tradewind_animal_feeders.added": "Added %s",
        "status.tradewind_animal_feeders.removed": "Removed %s",
    })
    write(f"assets/{NS}/lang/en_us.json", dict(sorted(lang.items())))


if __name__ == "__main__":
    main()
