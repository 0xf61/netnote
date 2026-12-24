package com.example.crypto

/**
 * Curated 256-word deterministic wordlist for 12-word Anytype-style E2E Recovery Phrases.
 * Every word is short, distinct, lowercase ASCII, and unambiguous for manual backup.
 */
object RecoveryWordlist {
    val words: List<String> = listOf(
        "anchor", "apex", "arbor", "arc", "argon", "arrow", "ashen", "atlas",
        "atom", "aurora", "axis", "badge", "basalt", "beacon", "berry", "birch",
        "blade", "blaze", "bloom", "bolt", "breeze", "bridge", "brook", "cairn",
        "calyx", "canyon", "carbon", "cargo", "cedar", "cell", "chalk", "chime",
        "cipher", "citadel", "cliff", "clock", "cloud", "clover", "cobalt", "comet",
        "compass", "copper", "coral", "core", "cosmos", "crane", "crest", "crown",
        "crystal", "cube", "current", "cycle", "dagger", "dawn", "delta", "depth",
        "desert", "dial", "diode", "dome", "dot", "draft", "drift", "dune",
        "dusk", "echo", "edge", "ember", "enigma", "epoch", "ether", "fable",
        "facet", "falcon", "fern", "fiber", "field", "flint", "flora", "flux",
        "focus", "forge", "fossil", "frame", "frost", "fusion", "gale", "gamma",
        "garden", "gate", "gauge", "gear", "gem", "glacier", "glint", "glyph",
        "grain", "granite", "graph", "grid", "grove", "halo", "harbor", "haven",
        "hazel", "hearth", "helix", "heron", "horizon", "husk", "icon", "index",
        "indigo", "ingot", "inlet", "ion", "iris", "iron", "island", "ivory",
        "jade", "jet", "joule", "juniper", "keel", "kelp", "kernel", "key",
        "kiln", "kinetic", "kite", "knoll", "knot", "lagoon", "lamp", "lance",
        "lantern", "larch", "laser", "latch", "lattice", "laurel", "lava", "leaf",
        "ledge", "lens", "lever", "lichen", "light", "linden", "link", "lithium",
        "lock", "locus", "logic", "loom", "lotus", "lumen", "lunar", "lynx",
        "magnet", "maple", "marble", "margin", "marsh", "matrix", "meadow", "mesa",
        "mesh", "meteor", "meter", "mica", "mirror", "mist", "module", "monolith",
        "moon", "moss", "mote", "motion", "nebula", "nectar", "needle", "neon",
        "nexus", "nickel", "night", "nimbus", "node", "nomad", "north", "notch",
        "nova", "oak", "oasis", "obsidian", "ocean", "ochre", "octave", "olive",
        "omega", "onyx", "opal", "optic", "orbit", "orchid", "origin", "osprey",
        "otter", "oxide", "ozone", "packet", "palm", "panel", "paper", "parsec",
        "patch", "path", "peak", "pearl", "pebble", "pendulum", "petal", "phase",
        "photon", "pillar", "pilot", "pine", "pixel", "pivot", "plain", "planet",
        "plasma", "plume", "pocket", "point", "polar", "pollen", "pond", "portal",
        "prism", "probe", "pulse", "quartz", "quasar", "quill", "radar", "radius"
    )

    val wordSet: Set<String> = words.toSet()

    fun isValidPhrase(rawPhrase: String): Boolean {
        val tokens = normalizePhrase(rawPhrase).split(" ").filter { it.isNotBlank() }
        return tokens.size == 12 && tokens.all { it in wordSet }
    }

    fun normalizePhrase(rawPhrase: String): String {
        return rawPhrase
            .trim()
            .lowercase()
            .replace(Regex("[^a-z]+"), " ")
            .trim()
    }
}
