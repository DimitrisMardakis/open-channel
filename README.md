# Open Channel

**Radio for Simple Voice Chat.** Talk across the world through handheld radios, radio blocks and set up complex antenna networks to talk over long distances. Plan your equipment reallistically around the terrain, buildings and what your equipment allows for best performance.

Open Channel is an addon for [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) on NeoForge 1.21.1. It aims for realistic radio behaviour while staying light on servers, even with large worlds and big antenna networks.

> **Alpha.** Expect bugs. Back up your worlds. Not survival ready and most things are subject to change/be rebalanced.

was lowkey built for the portolan modpack but we decided it was good enough to be its own standalone mod

---

## Radios
- **Handheld radios** to talk and listen on any frequency, works directly from within the inventory and heard by the holder.
- **Radio block** that plays whatever is on their frequency to everyone nearby as a source, based on proximity. 

## Antennas and networks
A handheld radio can reach so far until it falls off completely. Build antennas to cover more ground and link distant places together.
- **Masts:** the taller the tower, the longer it reaches effectively.
- **Feed lines:** thin, shielded and hardline (tiered) cables lose different amounts of signal on the way up the mast.
- **Antenna settings:**
  - **Listen:** hears what goes on the network and passes it to nearby radios.
  - **Transmit:** send a signal down the antenna chain to reach further places. Pair with an antenna set to "Listen" to create transceiver site.
  - **Local:** acts like a local station. Picks up signals from the network and serves the radios around it and plays its own site's stations, but doesn't carry traffic over to other antennas.
  - **Relay:** receive from other antennas and propagate the signal down the chain. Needs a **duplexer** in order to turn one antenna into both a transmitter and receiver. Cheaper than a tranceiver site but less effective.
- **Sector panels** aim an antenna's signal in one direction with adjustable swing and tilt, boosting gains towards that direction. Lose power towards other sides in return.
- **Frequency lists:** allow or block frequencies, either for one antenna or for a whole site.
- **Equipment racks and a mainframe** tie each site's equipment together.

## Radio stations
Run your own station and broadcast music across the network.
- **A station block** connects to a site's mainframe and plays audio over the seleced frequency.
- **Playlists** from audio files with audio controls (Next/Previous, Loop modes, Shuffle).
- **Internet streams:** add links to online radio streams and audio to listen directly within the game.
  
## Signals that follow the world
Your location matters. Various geological features affect signals differently.
- **Terrain:** hills and mountains block signals, and the ground the wave travels over is taken into account.
- **Buildings and materials:** stone, wood, glass, water and metal each block a different amount, and how much depends on the frequency. A metal box made from blocks of iron works as a Faraday cage.
- **Reflections and multipath:** signals will bounce off the ground and buildings, reaching places a straight line can't.
- **Indoors vs. outdoors:** being in a building matters and how many paths of escape to open air play a role to signal quality.
- **Static:** signals get weaker progressivelly, adding hiss and break up instead of cutting out at once.
- **Doppler:** fast-moving radio signals shift in pitch.
- **Band plan:** AM broadcast, FM broadcast, aviation AM and marine FM, with radios and screens showing the mode and switching between kHz and MHz.

## AM and FM range
The two broadcast bands behave differently, like real radio.
- **FM and up** travel in straight lines. The world curves away like a small planet (configurable), so even towers on mountains lose sight of each other after a few kilometres. Two 32-block masts on shielded cable link up to about 1,500 blocks apart, so 6 to 8 of them can relay across roughly 10 km. Handhelds reach each other at about 250 blocks.
- **AM** follows the ground instead, fading with distance, and lower frequencies carry further. An AM station can be heard from thousands of blocks away.
- **Antenna size matters on AM.** An AM antenna works best a quarter wave tall, about 50 blocks at 1000 kHz. Antennas also send with far more power than a handheld, so a handheld radio can listen to AM stations but can't send on AM.

## Airships and moving builds
Works with **Sable** and mods built on it, such as Aeronautics. Radios and antennas on a moving ship send from wherever the ship really is: range and height update as it flies, and panels turn with it.

## Built for servers
The signal model is designed to stay cheap with many players and large antenna networks. The network only recalculates the parts that actually changed, and expensive checks are cached and spread over time.

---

## Planned features
- **Antenna tuning:** IRL antennas work best at the frequency they're tuned to.
- **Band-specific panels:** antenna panels designed for particular bands, each with its own beam shape, strengths and weaknesses.
- **Towers:** large multiblock antennas, where tower height, ground radials and multiple towers shape how far and where the signal goes.

---

## Requirements
- NeoForge 1.21.1
- Simple Voice Chat, on both the server and every client
- Optional: Sable, for radios and antennas on airships
