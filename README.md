# NHFastEncoder (GTNH 2.9 client-side addon)

Queue recipes from NEI bookmarks, edit them once, then encode them all in a Pattern Terminal and
upload each pattern to the interface bound to its machine. Client-side only: works on servers
that don't have it, since it only sends packets AE2 and Not Enough Energistics already accept.

Built against NEI 2.8.145-GTNH, AE2 rv3-beta-1073-GTNH, NotEnoughEnergistics 1.7.45.

## Use

1. **Pick.** In any inventory screen, hover a bookmark in an NEI bookmark *group* and press **Y**:
   the whole group is queued. Hovering an ungrouped bookmark queues just that recipe.
   **Shift+Y** queues every bookmarked recipe. Y with nothing hovered opens the queue.
   In NEI's recipe window, the list button beside each recipe queues it without a bookmark (click
   again to take it out), and so does Y over a recipe's result.
2. **Edit** (the queue screen opens after picking):
   - click an output to drop it (byproducts); click again to keep it
   - click the multiplier to type one: `64`, `1.5k`, `9*64`, or `=1000` for enough runs to make 1000 of
     the main output. Tab goes to the next recipe, Enter finishes, Esc undoes.
   - **Set all** at the top types one multiplier for every recipe
   - the mouse wheel, `-` and `+` still work: Shift for steps of 10, right-click to halve or double
   - click the machine name to change it, e.g. `LCR`. It is remembered for that NEI recipe type
     and applied to every queued recipe of that type.
   - under the machine is its setup: the programmed circuit and the mold or extruder shape
     (`Gear`, `circuit 3`). Both are read from the recipe and decide which interface the
     pattern goes to.
   - rows marked **Skipped** make something your system can already craft. Click one to encode
     it anyway; click its orange arrow to skip it again.
   - **Missing** below the list shows every ingredient that no pattern makes and that isn't queued.
     Click one for its recipes in NEI, click the list button beside the one you want, and you are back in the
     queue with it added (hold Shift to stay in NEI). Right-click the ones you supply yourself to
     hide them. Open the Interface Terminal once first, so the mod knows your patterns.
   - **Export** copies the queue and your machine names as text; **Import** adds what's in such a
     text. Send it to a friend, or use it in another world. Your own machine names are kept, and
     interface bindings are never included.
3. **Encode.** Open a Pattern Terminal (any kind) and click **Encode N recipes** to its left.
   Patterns go to your inventory. It stops if blank patterns or inventory space run out.
4. **Bind** (once per machine setup). Open the Interface Terminal and click the machine in the panel on
   its left. The binding screen lists machines on the left and interfaces on the right:
   - pick a machine, then click every interface its patterns should go to. Click again to unbind.
   - the best matches by name come first. Both lists scroll and have a search box.
   - **To bind** shows machines you have recipes for but no interface yet, **In use** those with
     queued or waiting recipes, **All** everything the mod knows.
   - with several interfaces, uploads go to whichever has the most free slots.

   You can also stay in the terminal: click an interface in its list (green outline) and click
   **Bind to ...**, or hover one of its pattern slots and press **B**. Bindings are saved per world/server.

   **Or let it guess:** click **Auto-bind**. It reads interface names like `LCR [3]` (Large Chemical
   Reactor, circuit 3), `Mixing [2]` (Mixer, circuit 2) or `Extruder (Gear)` (Extruder with the gear
   shape) and lists its guesses. Say **Yes** or **No** to each (click the machine to switch between
   guesses), then **Apply**. A name without a circuit means circuit 0; `[3]`, `(3)`, `#3`, `c3` and a
   plain `3` at the end all work, also after a mold: `Solidifier (Ingot) 2`. Denied guesses aren't
   offered again; Shift-click Auto-bind in the terminal to forget them.
5. **Upload.** In the Interface Terminal click **Upload N patterns**: each pattern goes into a free
   slot of its machine's interface.
6. **Check.** In the Interface Terminal click **Check patterns** to look for mistakes in every pattern it
   shows:
   - **Duplicates:** several patterns for one item. Exact copies are listed last, since they are normal
     for machines sharing work.
   - **Wrong machine:** the interface is bound to a machine that doesn't run that recipe, or to another
     circuit or mold. Only bound interfaces can be checked. The recipes are looked up in NEI, which takes a moment.
   - **No source:** ingredients no pattern makes
   - **Loops:** items that can only be made from each other, so AE2 can never start

   Click a line to go to that pattern in the terminal; its slot gets an orange outline. **Hide** the
   ones that are on purpose.

**Molds and extruder shapes** work like circuits: they stay out of the pattern, and each one can have its
own interface. An interface bound to **any mold** takes the patterns of every mold that has no interface
of its own. Recipes queued or encoded before version 0.4.0 don't know their mold; pick them from the
bookmarks again and they are updated in place.

Programmed circuits are always left out of patterns: put the circuit in the machine itself, and bind
each machine + circuit to the interface feeding that machine.

**What counts as "already craftable":** every output of every pattern the Interface Terminal
shows, refreshed while it is open and remembered per world, plus patterns encoded and waiting for
upload. A recipe is skipped when its main output (its first output that isn't dropped) is in that
list. Items are compared by item and damage, fluids by fluid. Turn it off with `skipExisting` in the
config. Open the Interface Terminal once before encoding so the list is current.

Keys are under Controls > NHFastEncoder; timings are in `config/nhfastencoder.cfg`. The panel sits
100px left of each terminal; change the gap with `buttonGap` there. On a narrow screen the gap shrinks, then
the panel, and failing that the buttons go below/above the terminal.

## Build

`./gradlew build` → `build/libs/nhfastencoder-<version>.jar`
