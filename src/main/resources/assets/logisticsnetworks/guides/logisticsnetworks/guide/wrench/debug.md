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

Each entry shows the block, the node's label, its coordinates and dimension, then the channel number and the reason. Nodes that work are not listed. Press **Rescan** after fixing something.

Wrong settings are red and settings that work are green. Tags and coordinates have their own colors.

Press **Copy** to copy the open tab as Markdown, ready to paste into Discord. Wrong settings get a cross and working ones a check mark.

## Good to Know

- A sender counts as working when at least one receiver can take something from it. A channel with several resources counts as working when one of them can move.
- Channels linked through a Server Rack count as partners. Only nodes of the network you clicked are listed.
- A recipe whose ingredients each fit the receiver, but not all together, is not reported.
