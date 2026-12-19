# NHFastEncoder (GTNH 2.9 client-side addon)

Queue recipes from NEI bookmarks, edit them once, then encode them all in a Pattern Terminal and
upload each pattern to the interface bound to its machine. Client-side only: works on servers
that don't have it, since it only sends packets AE2 and Not Enough Energistics already accept.

Built against NEI 2.8.145-GTNH, AE2 rv3-beta-1073-GTNH, NotEnoughEnergistics 1.7.45.

## Use

1. **Pick.** In any inventory screen, hover a bookmark in an NEI bookmark *group* and press **Y**:
   the whole group is queued. Hovering an ungrouped bookmark queues just that recipe.
   **Shift+Y** queues every bookmarked recipe. Y with nothing hovered opens the queue.
2. **Edit** (the queue screen opens after picking):
   - click an output to drop it (byproducts); click again to keep it
   - `-` / `+` or the mouse wheel on `xN` sets the multiplier (Shift = 10)
   - click the machine name to change it, e.g. `LCR`. It is remembered for that NEI recipe type
     and applied to every queued recipe of that type.
   - the grey `cN` next to the machine is the recipe's programmed circuit (`c0` when it has none).
     It is read from the recipe automatically and decides which interface the pattern goes to.
   - rows marked **Skipped** make something your system can already craft. Click one to encode
     it anyway; click its orange `=>` to skip it again.
3. **Encode.** Open a Pattern Terminal (any kind) and click **Encode queue (N)** to its left.
   Patterns go to your inventory. It stops if blank patterns or inventory space run out.
4. **Bind** (once per machine and circuit). Open the Interface Terminal, pick e.g. `LCR c3` with `<` `>`,
   click the interface for that machine in the list (it gets a green outline) and click **Bind**, or
   hover one of its pattern slots and press **B**. A machine can have several interfaces: bind each one the same way, and uploads go to
   whichever has the most free slots. Binding an interface that is already bound removes it;
   Shift-click the machine name to unbind all of them. Bindings are saved per world/server.
   **Or let it guess:** click **Auto-bind** in the Interface Terminal. It reads interface names
   like `LCR [3]` (Large Chemical Reactor, circuit 3) or `Mixing [2]` (Mixer, circuit 2) and lists
   its guesses. Say **Yes** or **No** to each (click the machine to switch between guesses), then
   **Apply**. A name without a circuit means circuit 0; `[3]`, `(3)`, `#3`, `c3` and a plain `3` at the end all work.
   Denied guesses aren't offered again; Shift-click Auto-bind to forget them.
5. **Upload.** In the Interface Terminal click **Upload (N)**: each pattern goes into a free
   slot of its machine's interface.

Programmed circuits are always left out of patterns: put the circuit in the machine itself, and bind
each machine + circuit to the interface feeding that machine.

**What counts as "already craftable":** every output of every pattern the Interface Terminal
shows, refreshed while it is open and remembered per world, plus patterns encoded and waiting for
upload. A recipe is skipped when its main output (its first output that isn't dropped) is in that
list. Items are compared by item and damage, fluids by fluid. Turn it off with `skipExisting` in the
config. Open the Interface Terminal once before encoding so the list is current.

Keys are under Controls > NHFastEncoder; timings are in `config/nhfastencoder.cfg`. The buttons sit in a
column 100px left of each terminal; change the gap with `buttonGap` there. On a screen too narrow for that,
the gap shrinks, and failing that the buttons go below/above the terminal.

## Build

`./gradlew build` → `build/libs/nhfastencoder-<version>.jar`
