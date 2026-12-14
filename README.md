Sync
====================

Crafting recipes:

Sync Core:-
(change ender pearl with beacon for HardcoreMode)
[Daylight Sensor] [Lapis Block] [Daylight Sensor]
[ Nether Quartz ] [Ender Pearl] [ Nether Quartz ]
[    Emerald    ] [RedstoneBlk] [    Emerald    ]

Shell Constructor:-
[ Obsidian ] [Sync Core ] [ Obsidian ]
[Glass Pane] [Glass Pane] [Glass Pane]
[ Obsidian ] [ Redstone ] [ Obsidian ]

Shell Storage:-
[ Obsidian ] [    Sync Core      ] [ Obsidian ]
[Glass Pane] [    Iron Block     ] [Glass Pane]
[ Obsidian ] [Iron Pressure Plate] [ Obsidian ]

Treadmill:-
[            ] [            ] [Daylight Sensor]
[Black Carpet] [Black Carpet] [    Iron Bar   ]
[  Obsidian  ] [  Obsidian  ] [    Redstone   ]

====================

Mod use:

This mod provides clones, or as we like to call it, "shells".
These shells are basically a new individual, with their own
inventory, experience level, and even gamemode.

However, what they lack, is a mind to control them. That's where
the player comes in. Each shell is biometrically tied to the
player who's sample is used to create it, and will allow the
player to "sync" their mind to the other shell, essentially
creating multiple player instances.

Place a shell constructor down and right click it to provide a sample
(warning, this hurts!). The shell constructor cannot work
without power, so put a treadmill down next to it and lure 
a Pig or a Wolf to the center of the treadmill to generate 
Piggawatts. A lead will help out out with this (you will get
it back). The shell constructor will begin building a shell.

Once the shell is constructed, you need to place down a shell
storage unit and supply redstone power to it. The indicator 
will switch to green and you can walk into the storage unit 
to activate it. You will see a radial menu pop up with the
list of available shells and their positions. Select the shell
in the constructor (labelled with the "Done" indicator) and
watch as you are synced into the new shell.

Shell syncing works cross dimensional too! Get to the nether 
and back through a shell! However, you cannot enter or leave
shells in the end due to.... technical difficulties.

By default, shells provide an "extra life" to the player.
When the shell you are using dies, you will immediately resync
to the nearest shell available. You can mark a preference shell
by right clicking a storage unit with a bed, labelling it as
a home storage unit. You can also name storage units with
a name tag. This "extra life" feature works in Hardcore mode,
so if you have an active backup shell you will not be forced
to abandon a hardcore world, but instead resync to another shell.

====================

Requirements:

- Minecraft 1.7.10 with Minecraft Forge (mod id `sync`, lowercase).
- iChunUtil is a REQUIRED dependency at runtime (CurseForge project 229060, file 2338149).
  No Sync API type references iChunUtil, so addon mods do not need it on their compile
  classpath (ARCH-14).
- Morph, CoFH Core and WAILA are optional: Morph changes player rendering and guards,
  CoFH Core enables the RF energy bridge, and WAILA adds the tooltip provider. They are
  only needed if those mods are used.

====================

Configuration:

Options are edited through iChunUtil's config GUI (the mod options screen). The two
categories are `gameplay` and `clientOnly`.

Gameplay:

- `shellConstructionPowerRequirement` (default `48000`): power required to construct a shell.
- `shellStoragePowerRequirement` (default `0`): power per tick in piggawatts to keep shell storage active; `0` = none.
- `allowCrossDimensional` (default `1`): cross-dimensional syncing; `0` = no, `1` = yes but not The End, `2` = even The End.
- `reduceHealthOnDeathSync` (default `0`): additive health reduction on death sync (`2` = 1 heart).
- `damageGivenOnShellConstruction` (default `2`): half hearts of damage given when a new shell is constructed.
- `overrideDeathIfThereAreAvailableShells` (default `1`): override death if other shells exist; `0` = no, `1` = storage units only, `2` = storage and constructors.
- `prioritizeHomeShellOnDeath` (default `true`): prioritize home shells when resyncing on death.
- `crossDimensionalSyncingOnDeath` (default `true`): allow cross-dimensional syncing on death.
- `allowChunkLoading` (default `true`): chunkload shells (experimental, may crash your world).
- `dimensionBlacklist` (default empty): comma-separated numeric dimension ids where syncing is forbidden, e.g. `-1,1`.
- `treadmillBlacklist` (default empty): comma-separated fully-qualified entity class names banned from treadmills; subclasses are also excluded.
- `keepInventoryOnSync` (default `false`): keep the carrying inventory on sync instead of restoring the shell's stored inventory.
- `hardcoreMode` (default `2`): hardcore recipes; `0` = no, `1` = yes, `2` = only on actual Hardcore mode.
- `ratioRF` (default `2`): Redstone Flux to Piggawatt ratio; default 1 RF creates 2 PG.

Client Only:

- `showAllShellInfoInGui` (default `1`): show all shell info in the GUI; `0` = no, `1` = name only, `2` = full detail.

====================

For modders:

If you wish for your entity to be able to used on the treadmill,
you need to send an IMC to "sync" with the key as "treadmill" and the
message in the format classPath:power. The message target is the modid
`sync` (lowercase); IMC targets are matched case sensitively, so "Sync"
is not delivered. classPath has to include the packages as well eg
net.minecraft.entity.passive.EntityWolf. Power has to be an integer.

Example:

FMLInterModComms.sendMessage("sync", "treadmill", "net.minecraft.entity.passive.EntityWolf:4");

Will register EntityWolf with the power of 4

For mods that compile against Sync, `SyncAPI.registerTreadmillEntity(Class, int)` is the preferred programmatic entry point: it is typed and superclass-aware, so registering a base class covers its subclasses. The IMC message remains supported for modpacks that cannot compile against the mod.

====================

Testing:

The build ships three layers of automated tests.

Unit tests (JUnit 4 + Mockito) live in src/test/java and run on a Java 8 toolchain because the mod targets
Java 8 bytecode. They cover the headless logic: the shell registry, the network packet codecs, the tile
entities, the dual block, the items and the mod-lifecycle event handler.

    ./gradlew test

JaCoCo is attached to the test run. The reports land in build/reports/jacoco/test, and `check` fails the build
when line or branch coverage drops below the floor configured in addon.gradle.kts:

    ./gradlew jacocoTestReport
    ./gradlew jacocoTestCoverageVerification
    ./gradlew check

In-game tests live in src/gameTest/java behind a separate `gameTest` source set, so they never reach the
published jar. `gameTestServer` boots a real dedicated server, runs the assertions in
com.mrfuzzihead.sync.gametest, prints a per-check log, then exits with status 0 (SYNC_GAMETEST_OK) or 1
(SYNC_GAMETEST_FAILED):

    mkdir -p run/server && echo "eula=true" > run/server/eula.txt
    ./gradlew gameTestServer

The game test is not instrumented for coverage: in a Forge 1.7.10 dev launch the runtime class bytes differ from
the compiled classes, so an in-game exec file cannot be merged into the unit-test report. JaCoCo measures the
headless suite, which is where the reproducible number lives.

====================

Trivia:

This mod is loosely based off CorridorDigital's Sync web series
(go check it out, seriously!), but the idea for it came from
GTA V's character switching.