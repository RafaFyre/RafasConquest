Rafa's Conquest data: quests, dialogue, court issues and techs, as .toml files. Copied out to mods/RafasConquest/ when missing.

quests/    One file per kind of quest; subfolders are fine. Add a file to add a quest; set weight = 0 to switch one off.
dialogue/  Everything characters say and the game tells players: talk, the war council, battle orders and reports,
           heralds, feuds and the chronicle. A key is its file and place: greet in noble.toml is noble.greet.
           A line is a text, or a list of texts (one is said at random). {words} are filled in by the game.
court/     Court issues: one file per issue brought before the throne (see butchered_pig.toml for the fields).
           Add a file to add one; set weight = 0 to switch one off.
techs/     The tech tree: one file per age (bronze, steel, gunpowder, steam). Your file for an age replaces the mod's
           whole. Read each time the tech tree is opened; see steel.toml for the fields.
ideas/     A city's Idea Tree: one file per section (resources, countryside, city, society, hubs). Your file for a
           section replaces the mod's whole. Read each time the Idea Tree is opened; see city.toml for the fields.

The mod's own copies are read first, then yours: a line you leave out falls back to the mod's.
Read on server start, and again with /pve data reload.
