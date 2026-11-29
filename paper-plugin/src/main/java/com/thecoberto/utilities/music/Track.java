package com.thecoberto.utilities.music;

import org.bukkit.Material;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A song the Music Selector can play. First the vanilla music discs, in Bedrock's
 * order, then the game's other music (menu, biome, Nether and End tracks), which has
 * no disc. Paper can't read song lengths from the game, so they're listed here.
 *
 * Disc songs play their own sound event. The others only exist in shuffled pools
 * (music.game picks a random song), so the server resource pack gives each one its
 * own event, coberto.music.<id>, pointing at the game's file: no music is shipped.
 * Players without the pack hear nothing for those (see needsPack). The list must
 * match MUSIC in server-resource-pack/build.ps1. Lengths were read from the .ogg
 * files (26.2 asset index).
 */
public record Track(String id, String name, int length, String sound, Material icon) {
	private static final Map<String, Track> ALL = new LinkedHashMap<>();

	private static void add(String id, String name, int length) {
		Material icon = Material.matchMaterial("music_disc_" + id);
		if (icon == null) return; // not in this Minecraft version
		ALL.put(id, new Track(id, name, length, "minecraft:music_disc." + id, icon));
	}

	/** A track with no disc, played through the server resource pack. */
	private static void pack(String id, String name, int length, String file, Material icon) {
		ALL.put(id, new Track(id, name, length, "minecraft:coberto.music." + id, icon));
	}

	/** True for songs that only play for players with the server resource pack. */
	public boolean needsPack() {
		return sound.startsWith("minecraft:coberto.");
	}

	static {
		add("13", "13", 178);
		add("cat", "Cat", 185);
		add("blocks", "Blocks", 345);
		add("chirp", "Chirp", 185);
		add("far", "Far", 174);
		add("mall", "Mall", 197);
		add("mellohi", "Mellohi", 96);
		add("stal", "Stal", 150);
		add("strad", "Strad", 188);
		add("ward", "Ward", 251);
		add("11", "11", 71);
		add("wait", "Wait", 238);
		add("pigstep", "Pigstep", 149);
		add("otherside", "Otherside", 195);
		add("5", "5", 178);
		add("relic", "Relic", 218);
		add("creator", "Creator", 176);
		add("creator_music_box", "Creator (Music Box)", 73);
		add("precipice", "Precipice", 299);
		add("tears", "Tears", 175);
		add("lava_chicken", "Lava Chicken", 135);

		pack("a_familiar_room", "A Familiar Room", 242, "music/game/a_familiar_room", Material.NOTE_BLOCK);
		pack("an_ordinary_day", "An Ordinary Day", 332, "music/game/an_ordinary_day", Material.NOTE_BLOCK);
		pack("ancestry", "Ancestry", 344, "music/game/ancestry", Material.NOTE_BLOCK);
		pack("below_and_above", "Below and Above", 213, "music/game/below_and_above", Material.NOTE_BLOCK);
		pack("broken_clocks", "Broken Clocks", 214, "music/game/broken_clocks", Material.NOTE_BLOCK);
		pack("bromeliad", "Bromeliad", 313, "music/game/bromeliad", Material.NOTE_BLOCK);
		pack("clark", "Clark", 202, "music/game/clark", Material.NOTE_BLOCK);
		pack("comforting_memories", "Comforting Memories", 276, "music/game/comforting_memories", Material.NOTE_BLOCK);
		pack("aria_math", "Aria Math", 310, "music/game/creative/aria_math", Material.PAINTING);
		pack("biome_fest", "Biome Fest", 383, "music/game/creative/biome_fest", Material.PAINTING);
		pack("blind_spots", "Blind Spots", 333, "music/game/creative/blind_spots", Material.PAINTING);
		pack("dreiton", "Dreiton", 497, "music/game/creative/dreiton", Material.PAINTING);
		pack("haunt_muskie", "Haunt Muskie", 362, "music/game/creative/haunt_muskie", Material.PAINTING);
		pack("taswell", "Taswell", 515, "music/game/creative/taswell", Material.PAINTING);
		pack("crescent_dunes", "Crescent Dunes", 249, "music/game/crescent_dunes", Material.NOTE_BLOCK);
		pack("danny", "Danny", 256, "music/game/danny", Material.NOTE_BLOCK);
		pack("deeper", "Deeper", 304, "music/game/deeper", Material.NOTE_BLOCK);
		pack("dry_hands", "Dry Hands", 69, "music/game/dry_hands", Material.NOTE_BLOCK);
		pack("ebb", "Ebb", 307, "music/game/ebb", Material.NOTE_BLOCK);
		pack("echo_in_the_wind", "Echo in the Wind", 297, "music/game/echo_in_the_wind", Material.NOTE_BLOCK);
		pack("eld_unknown", "Eld Unknown", 297, "music/game/eld_unknown", Material.NOTE_BLOCK);
		pack("alpha", "Alpha", 603, "music/game/end/alpha", Material.END_STONE);
		pack("boss", "Boss", 345, "music/game/end/boss", Material.END_STONE);
		pack("the_end", "The End", 905, "music/game/end/the_end", Material.END_STONE);
		pack("endless", "Endless", 403, "music/game/endless", Material.NOTE_BLOCK);
		pack("featherfall", "Featherfall", 345, "music/game/featherfall", Material.NOTE_BLOCK);
		pack("fireflies", "Fireflies", 156, "music/game/fireflies", Material.NOTE_BLOCK);
		pack("floating_dream", "Floating Dream", 206, "music/game/floating_dream", Material.NOTE_BLOCK);
		pack("haggstrom", "Haggstrom", 192, "music/game/haggstrom", Material.NOTE_BLOCK);
		pack("home", "Home", 381, "music/game/home", Material.NOTE_BLOCK);
		pack("infinite_amethyst", "Infinite Amethyst", 272, "music/game/infinite_amethyst", Material.NOTE_BLOCK);
		pack("key", "Key", 62, "music/game/key", Material.NOTE_BLOCK);
		pack("komorebi", "Komorebi", 288, "music/game/komorebi", Material.NOTE_BLOCK);
		pack("left_to_bloom", "Left to Bloom", 343, "music/game/left_to_bloom", Material.NOTE_BLOCK);
		pack("lilypad", "Lilypad", 236, "music/game/lilypad", Material.NOTE_BLOCK);
		pack("living_mice", "Living Mice", 188, "music/game/living_mice", Material.NOTE_BLOCK);
		pack("memories", "Memories", 246, "music/game/memories", Material.NOTE_BLOCK);
		pack("mice_on_venus", "Mice on Venus", 281, "music/game/mice_on_venus", Material.NOTE_BLOCK);
		pack("minecraft", "Minecraft", 261, "music/game/minecraft", Material.NOTE_BLOCK);
		pack("ballad_of_the_cats", "Ballad of the Cats", 280, "music/game/nether/ballad_of_the_cats", Material.CRIMSON_NYLIUM);
		pack("concrete_halls", "Concrete Halls", 260, "music/game/nether/concrete_halls", Material.CRIMSON_NYLIUM);
		pack("chrysopoeia", "Chrysopoeia", 304, "music/game/nether/crimson_forest/chrysopoeia", Material.CRIMSON_NYLIUM);
		pack("dead_voxel", "Dead Voxel", 304, "music/game/nether/dead_voxel", Material.CRIMSON_NYLIUM);
		pack("rubedo", "Rubedo", 313, "music/game/nether/nether_wastes/rubedo", Material.CRIMSON_NYLIUM);
		pack("so_below", "So Below", 319, "music/game/nether/soulsand_valley/so_below", Material.CRIMSON_NYLIUM);
		pack("warmth", "Warmth", 240, "music/game/nether/warmth", Material.CRIMSON_NYLIUM);
		pack("nightly", "Nightly", 303, "music/game/nightly", Material.NOTE_BLOCK);
		pack("one_more_day", "One More Day", 279, "music/game/one_more_day", Material.NOTE_BLOCK);
		pack("os_piano", "O's Piano", 276, "music/game/os_piano", Material.NOTE_BLOCK);
		pack("oxygene", "Oxygene", 70, "music/game/oxygene", Material.NOTE_BLOCK);
		pack("pokopoko", "Pokopoko", 305, "music/game/pokopoko", Material.NOTE_BLOCK);
		pack("puzzlebox", "Puzzlebox", 300, "music/game/puzzlebox", Material.NOTE_BLOCK);
		pack("shores", "Shores", 320, "music/game/shores", Material.NOTE_BLOCK);
		pack("stand_tall", "Stand Tall", 309, "music/game/stand_tall", Material.NOTE_BLOCK);
		pack("subwoofer_lullaby", "Subwoofer Lullaby", 210, "music/game/subwoofer_lullaby", Material.NOTE_BLOCK);
		pack("aerie", "Aerie", 297, "music/game/swamp/aerie", Material.LILY_PAD);
		pack("firebugs", "Firebugs", 313, "music/game/swamp/firebugs", Material.LILY_PAD);
		pack("labyrinthine", "Labyrinthine", 325, "music/game/swamp/labyrinthine", Material.LILY_PAD);
		pack("sweden", "Sweden", 230, "music/game/sweden", Material.NOTE_BLOCK);
		pack("watcher", "Watcher", 333, "music/game/watcher", Material.NOTE_BLOCK);
		pack("axolotl", "Axolotl", 304, "music/game/water/axolotl", Material.PRISMARINE);
		pack("dragon_fish", "Dragon Fish", 373, "music/game/water/dragon_fish", Material.PRISMARINE);
		pack("shuniji", "Shuniji", 245, "music/game/water/shuniji", Material.PRISMARINE);
		pack("wending", "Wending", 315, "music/game/wending", Material.NOTE_BLOCK);
		pack("wet_hands", "Wet Hands", 90, "music/game/wet_hands", Material.NOTE_BLOCK);
		pack("yakusoku", "Yakusoku", 272, "music/game/yakusoku", Material.NOTE_BLOCK);
		pack("beginning_2", "Beginning 2", 183, "music/menu/beginning_2", Material.GRASS_BLOCK);
		pack("floating_trees", "Floating Trees", 245, "music/menu/floating_trees", Material.GRASS_BLOCK);
		pack("moog_city_2", "Moog City 2", 184, "music/menu/moog_city_2", Material.GRASS_BLOCK);
		pack("mutation", "Mutation", 195, "music/menu/mutation", Material.GRASS_BLOCK);
	}

	/** id -> track, in menu order. */
	public static Map<String, Track> all() {
		return ALL;
	}
}
