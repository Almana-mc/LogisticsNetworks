---
navigation:
  title: Patterns
  parent: filters/index.md
  position: 1
---

# Patterns

With AE2 or Refined Storage installed, an encoded pattern in a filter makes the channel send whole recipe sets instead of loose resources. A pattern can mix items, fluids and Mekanism chemicals. With a pattern for 2 iron + 1000 mB water, receivers only ever get 2 iron and 1000 mB water together, never the iron on its own.

## Adding a pattern

Hold an encoded pattern and click a cell in the filter, or shift-click the pattern from your inventory. The filter keeps a copy and you keep the pattern. The cell shows the pattern with what it makes in the corner. Right-click a cell with a pattern to add it as a plain item instead, for moving patterns around.

The filter reads the pattern once. If you re-encode the pattern later, click it into the filter again.

## Input settings

Hold **Modifier Key 2** (Ctrl by default) and click the cell to see the pattern's inputs. Press **#** on an item input to switch between the exact item and its tags. Press the **pencil** next to an input to open the same advanced entry page normal filter entries use. The pencil turns green when Side, NBT or Slots differ from the default. Batch changes don't count. Press the back button or Esc to return.

- **Batch**: how much of this input goes into one set. It starts at the pattern's amount; fluids and chemicals are in mB.
- **Side**: which face of the receiving block the input goes in through. This works for items, fluids and chemicals. **Same as node** uses the face the node sits on. A vanilla Furnace takes raw iron on **Up** and coal on **North**, all from one node.
- **NBT** (items only): **Strict** (the default) only sends items with exactly this NBT. Turn Strict off to send any item of this type, or press **Edit** to add NBT rules or raw SNBT, just like a filter entry.
- **Slots** (items only): the receiver slots it goes into, like `0-2, 5`. Slots start at 0, and `!3` means every slot but 3. The button next to it switches between **Allowed** (fill the listed slots like normal) and **Split** (share the amount evenly over the listed slots, leftovers to the first ones).

A pattern entry keeps up to 12 different inputs (extra inputs are dropped) and up to 4096 of each item.

Close the editor to go back to the filter. Patterns can't be edited from the computer graph or from a filter item held in your hand. A pattern in an import channel's filter does nothing.

## Sending sets

A channel with a pattern sends whole sets: items, fluids and chemicals together. The pattern's kinds must be switched on in **Resources** on the sender and on each receiver. The receivers are the import channels with the same number. A receiver must accept every resource in the set through its side. Chemicals need a Mekanism Chemical Upgrade on the sending node.

Each operation gives every receiver at most one set, so a machine never gets several recipes at once. The channel's **Batch** for each kind in the Resources popover sets how many sets leave per operation: with an Item batch of 64 and a pattern for 2 iron + 1 coal, up to 21 sets go out, one per receiver. A set bigger than the batch still goes out, one per operation.

- **Priority / Nearest / Farthest / Equal Distribution**: one set to each receiver in order until the batch runs out.
- **Priority Robin**: one set to one receiver per operation, rotating.

If a receiver can't fit a whole set, it gets nothing.

## Blocking

Turn on **Blocking** in the pattern editor to send only to receivers that hold none of this channel's recipe inputs, in any slot or tank on the sides the pattern uses. Machines that take several recipes then never get two recipes mixed.

## Mixing with normal filters

A filter can hold patterns and normal entries together. Recipe sets go first, then the normal entries move loose resources of their own kind. With a pattern, the channel sends only whole sets plus loose filter entries, so other kinds, including Energy and Source, don't move. Both share the kind's Batch: loose entries only move what the sets leave that operation.

## Recipe Cards

Recipe Cards can no longer be crafted or added to filters. Cards already in a filter keep working like pattern entries: they send their recipe, and Ctrl+click opens the same editor. To replace one, click its cell with an empty hand and add the matching pattern.
