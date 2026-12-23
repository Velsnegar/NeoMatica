# NeoMatica

An unofficial port of [Schematica](https://github.com/Lunatrius/Schematica) by Lunatrius to NeoForge for Minecraft 1.21.1.

Reads `.nbt` (structure blocks, Create), `.schematic` (Minecraft 1.12 and older), `.litematic` (Litematica) and
`.schem` (WorldEdit, Sponge) files, and saves `.nbt`.

Everything is in one window with a tab for each task. Drag the window by the bar with the schematic name, pull at its edges or
corners to resize it, and double-click the bar to restore it. Before printing, choose what may happen to blocks that are already
there (the same four modes as Create's schematicannon), whether chests and machines are protected, and whether to go on
without missing items. In survival mode the printer breaks what is in the way with your best tool. The Swap tab exchanges
one kind of block for another, including blocks of mods you do not have. The Chests tab shows where the chests linked
to the printer are.

See `NOTICE.md` for credits and licenses.

## Building

Requires JDK 21. Run `gradlew build`; the jar is written to `build/libs`.

On Windows, if Gradle fails with `Unable to establish loopback connection`, point Java's
Unix socket directory at another existing folder before running it:

    $env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$env:USERPROFILE\.gradle\uds"

## Status

- [x] Stage 0: project, configuration, key bindings
- [x] Stage 1: load schematics (`.nbt`, and `.schematic` from 1.12 and older)
- [x] Stage 2: render the preview
- [x] Stage 3: save schematics
- [x] Stage 4: printer, supply chests
- [ ] Stage 5: materials (done), flip/rotate (done), replace (done), server downloads
