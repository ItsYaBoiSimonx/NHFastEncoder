# NHFastEncoder for Minecraft 1.20.1

Queue recipes from EMI, edit them once, then encode them all in a Pattern Encoding Terminal and send each
pattern to the pattern provider bound to its machine. Client-side only: it uses the packets AE2 already
accepts, so the server doesn't need it.

This is the 1.20.1 (Forge) version, made for **GregTech Odyssey 0.5.6** (AE2 15.5.0, GregTech CEu 1.8.0,
EMI 1.1.24, Java 21). The GregTech: New Horizons version is on the `main` branch.

## Use

1. **Pick.** Press **Y** in any inventory screen or in EMI:
   - over an EMI favourite that remembers its recipe (favourite it from the recipe page) to queue that recipe
   - over a recipe on EMI's recipe page to queue it
   - in EMI's recipe tree to queue every recipe of the tree
   - **Shift+Y** queues all favourites that have a recipe. With nothing under the mouse, Y opens the queue.
2. **Edit** (the queue opens after picking):
   - click an output to drop it (byproducts); click again to keep it
   - `-` / `+` or the mouse wheel on `xN` sets the multiplier (Shift = 10)
   - click the machine name to change it, e.g. `LCR`; it applies to every recipe of that type
   - under the machine is its setup: the programmed circuit and the mold or extruder shape. Both are read
     from the recipe and decide which provider the pattern goes to. Anything else a recipe needs but doesn't use
     up counts as a mold too. They stay out of the pattern unless the provider takes all circuits, see below.
   - rows marked **Skipped** make something your network can already craft. Click one to encode it anyway.
3. **Encode.** Open a Pattern Encoding Terminal and click **Encode N recipes** to its left. Blank patterns come
   from the network, encoded ones go to your inventory. Processing, crafting, stonecutting and smithing work.
4. **Bind** (once per machine setup). Open a Pattern Access Terminal and click the machine in the panel on its
   left. Pick a machine, then click every provider its patterns should go to. With several providers, uploads go
   to whichever has the most free slots. You can also click a provider in the terminal's own list and then
   **Bind to ...**, or press **B** over one.

   **Or let it guess:** **Auto-bind** reads provider names like `LCR [3]` (Large Chemical Reactor, circuit 3),
   `Mixing 2` (Mixer, circuit 2) or `Extruder (Gear)`, and the machine a provider without a name of its own
   is attached to. Say **Yes** or **No** to each guess, then **Apply**. No circuit in the name means circuit 0;
   `Assembler -- all`, `Assembler [all]` or `Assembler (any)` means all circuits.
   Denied guesses aren't offered again; Shift-click Auto-bind to forget them.
5. **Upload.** Click **Upload N patterns** in the access terminal.

### One provider for all circuits

A machine that is programmable (Programmable Cover, Programmable Hatch, ME pattern hatches) sets its circuit slot
from GTMThings' **Virtual Item Provider**. Bind its provider to the machine's **all circuits** row, by hand or by
naming it like `Assembler -- all`. Patterns for it then start with the Virtual Item Provider of their circuit or
mold, the same item Ctrl+click adds in the 2-in-1 terminal. Recipes without a circuit get the empty one, which
clears the slot.

- Your network needs those items: put the circuits and molds in a **Virtual Item Supply Machine** (it supplies the
  empty one by itself). After encoding, the chat names
  the ones that are missing.
- A provider bound to one circuit wins over the one for all circuits, and its patterns stay without the item.
- Bind before you encode. If you encoded first, Upload puts those recipes back in the queue to encode again.
- Covers and hatches have one virtual slot. A recipe that needs more, such as a circuit and a mold, only works in
  machines with more, like the ME pattern hatches.

GregTech Odyssey's ME 2-in-1 Terminal and ExtendedAE's access terminal work too.

Keys are under Controls > NHFastEncoder. Settings, such as `skipExisting` and the distance between panel and
terminal (`buttonGap`), are in `config/nhfastencoder-client.toml`. If something is in the panel's way it moves to
the nearest free place; without enough room the buttons go below or above the terminal.

## Build

Other mods' jars aren't included. Copy these from the pack's `mods` folder into `libs/` under these names. A jar is
a zip file, so the first two can be taken out of `gtocore-0.5.6-pre1.jar` with any archive program.

| File in `libs/` | Where it is |
| --- | --- |
| `ae2-15.5.0.jar` | in `gtocore`: `META-INF/jarjar/appliedenergistics2-forge-15.5.0.jar` |
| `gtceu-1.8.0.jar` | in `gtocore`: `META-INF/jarjar/gtceu-1.20.1-1.8.0.jar` |
| `emi-1.1.24.jar` | `emi-1.1.24+1.20.1+forge.jar` |
| `ldlib-1.0.50.jar` | `ldlib-forge-1.20.1-1.0.50.jar` |

Then `./gradlew build` → `build/libs/nhfastencoder-1.20.1-<version>.jar`
