---
navigation:
  title: Debug
  parent: wrench/index.md
  position: 4
---

# Debug Mode

Use Debug mode when a network is not moving what you expect. It checks every node in the network and tells you why a channel is not sending or receiving.

Switch to it with the mode wheel (hold **R**) or **Modifier Key 1 (default: Shift) + Mouse Wheel**, then use **Secondary Interaction (default: Right Click)** on any node of the network. You need access to both the node and its network.

The scan is spread over several ticks, so large networks do not freeze the game. The bar shows progress and results appear as they are found. Scanning moves nothing and loads no chunks. Close the screen to stop.

## Tabs

- **Problems** — something needs changing: wrong side, wrong resource, no sender or receiver on the channel, a disabled partner, a missing upgrade, or a filter that lets nothing through.
- **Waiting** — nothing can move right now, but the setup may be fine: an empty source, a full receiver, redstone, a Stock limit, missing recipe ingredients, or a receiver whose filter items are not in stock.
- **Not loaded** — nodes in unloaded chunks. They do nothing until the chunk loads. Nodes from older worlds show no position until they have loaded once.

Each entry shows the block, the node's label, its coordinates and dimension, then the channel number and the reason. Nodes that work are not listed. Press **Rescan** after changing something yourself.

Wrong settings are red and settings that work are green. Tags and coordinates have their own colors.

Press **Copy** to copy the open tab as Markdown, ready to paste into Discord. Wrong settings get a cross and working ones a check mark.

## Fix a Problem

Problems that can be repaired from here have a **Fix** button. It repairs only that problem, then scans again.

- **Resource** — switches the channel to what the block can hold and its partners can use, and turns the rest off.
- **Side** — picks a side that works.
- **Upgrade** — takes the missing upgrade from your inventory, or from the AE2 or Refined Storage network your wrench is linked to. If there is none, a message tells you which upgrade to put in which node.
- **Filter** — asks if this is the filter you want. Keep it, use the suggested setting, or press **Edit filter** to open it. Closing the filter returns you to this screen.
- **Disabled partner** — asks before switching the channel on.

What was changed is shown under the list and in chat. There is no undo.

Nodes with the same label share their settings, so a fix changes all of them. If another node with that label already works, Fix leaves the channel alone and tells you.

Problems without the button need your decision, such as a channel with no sender or receiver. Nodes owned by someone else, and nodes in networks linked through a Server Rack, are never changed.

## Good to Know

- A sender counts as working when at least one receiver can take something from it. A channel with several resources counts as working when one of them can move.
- Channels linked through a Server Rack count as partners. Only nodes of the network you clicked are listed.
- A recipe whose ingredients each fit the receiver, but not all together, is not reported.
