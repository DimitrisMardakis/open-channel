# Open Channel

**Radio for Simple Voice Chat.** Talk across the world through handheld radios, radio blocks and set up complex antenna networks to talk over long distances. Plan your equipment reallistically around the terrain, buildings and what your equipment allows for best performance.

Open Channel is an addon for [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) on NeoForge 1.21.1. It aims for realistic radio behaviour while staying light on servers, even with large worlds and big antenna networks.

> Expect bugs and back up your worlds. Some things can still change or be rebalanced.

was lowkey built for the portolan modpack but we decided it was good enough to be its own standalone mod

---

## Radios
- **Handheld radios** to talk and listen on any frequency, works directly from within the inventory and heard by the holder.
- The code in the window of a handheld has Scrambler, Cipher and RSA modes. The radio stores one mode at a time. A placed radio only has the four Scrambler wheels on its back.
- **Private talk:** set the same four-digit scrambler code on two radios and only they understand each other. Everybody else on the frequency hears garble.
- **Radio block** that plays whatever is on their frequency to everyone nearby as a source, based on proximity. 

## Antennas and networks
A handheld radio can reach so far until it falls off completely. Build antennas to cover more ground and link distant places together.
- **Lattice towers:** build a lattice on top of an antenna base. The taller the tower, the longer it reaches effectively. On AM the height has to fit the frequency.
- **Tower cables:** thin, shielded and hardline (tiered) cables lose different amounts of signal on the way up the tower.
- **Landline rack:** a thin, shielded or hardline cable plugged in at both ends, up to 100 blocks long, runs from the antenna base to a landline rack, a module that fills a whole equipment rack. One rack per antenna, and its panel names the tower and shows what it is doing. Everything else plugs in with patch cables of up to 16 blocks.
- **Cable anchors:** put them on a ceiling, wall or floor and hang cables over them. Plug in one end, click the anchors on the way, then the other end. Cables on the same anchor sit side by side. Hold a carpet and right-click any cable to give it that colour.
- **What you connect decides what a tower does:**
  - **A transmitter** makes it send, for example your own radio station.
  - **A receiver** makes it listen. It doesn't send anything on by itself.
  - **A receiver cabled into a transmitter** makes a repeater. Use two towers, or do both on one with a **duplexer** (the higher frequency is less than twice the lower one) or a **diplexer** (twice or more, like AM and FM). With the wrong one, or two frequencies less than 3 channels apart, the receiver hears nothing while the transmitter is on. The landline rack's display says so. Repeaters pass a signal on to each other, so a row of them covers long distances. Put a splitter between the receiver and up to 4 transmitters to repeat on all of them, for example on FM and AM.
  - **A combiner** puts up to four transmitters on one tower, on any frequencies. Two cost 3 dB, three or four cost 6 dB. Two transmitters on the same frequency don't work, the higher input goes off air. It can also go on a branch of a diplexer, for example three FM stations and an AM station on one tower. Then only the stations on the combiner pay for it. A splitter doesn't join transmitters.
  - **Nothing connected**, or everything switched off, and the tower does nothing.
- **Sector panels** aim a tower's FM signal in one direction, with adjustable swing and tilt. They are stronger ahead and much weaker behind. Hang them on the side of the top 4 blocks that count. A tower with panels doesn't need a dipole, and four panels around it are about the same as one dipole. They only work on 88 to 108 MHz.
- **Yagi antenna:** the furthest reach in one direction, but only on a small part of the FM band. The short one covers about 4 MHz, the long one reaches further with a narrower beam and covers about 3 MHz. Hang it on the side of the top 4 blocks that count. Right-click it to turn it, sneak and right-click to choose the frequency. It helps small towers most. Yagis for different frequencies can share a tower.
- **Log-periodic antenna:** one direction, but on every frequency from 100 MHz up, also outside FM, like aviation and marine. Hang it on the side of the top 4 blocks that count and use another one on it to make the boom longer, up to 3 blocks. Longer reaches further with a narrower beam. Right-click a boom of 2 or 3 to make it start at 88 MHz instead, which costs some reach. It always points straight away from the tower. On its own frequency a Yagi reaches further.
- **FM needs an antenna on the tower:** put an FM dipole on top for 88 to 108 MHz, or hang a collinear, sector panels, a Yagi or a log-periodic on its side, with cable all the way down to the base. Any cable works, a better one loses less. AM and the other bands don't need one, but a log-periodic helps above FM.
- **Collinear antenna:** hang up to 3 sections above each other on the side of the tower instead of a dipole, with the top one in the top 4 blocks that count. More sections reach further all around, but the beam gets flatter, so it is weaker right below the tower and up in the air. It also only works on a part of the FM band, right-click it to choose which. With 3 sections that is about 6 MHz. It helps small and middle towers most.
- **Drafting table:** plan towers before you build them. It shows a contour map of the land that has been explored, plus live markers for your own stations and placed radios. A station is yours when a landline rack on its site is. Put down pins, pick the antenna, frequency, height and cable, and see which towers would reach each other, with how many dB to spare and what ground is in the way. Pick a tower and the map colours where a handheld would hear it. Your own towers show up on the map too, but only for you. To share one, right-click its landline rack with a name tag that has the other player's name on it, while they are online. Do it again to stop. It is an estimate and doesn't know about buildings.
- **Equipment racks and a mainframe** tie each site's equipment together. The mainframe touches one rack, and every rack joined to that one by touching or by patch cable belongs to the site. The controls are on the front of a rack and the cable ports on the back, so leave room behind it.

## Radio stations
Run your own station and broadcast music across the network.
- **A station block** goes on air through a patch cable to a transmitter, on the transmitter's frequency. It belongs to the site of the rack it is cabled to and doesn't have to touch the mainframe. Switch the transmitter off and the station goes silent.
- **Several transmitters at once:** cable the station into a splitter's `In` and the outputs into up to 4 transmitters, for example one on FM and one on AM, on one tower or on several. An effect after the splitter only changes that output. The Frequencies page on the station's screen shows every frequency and what is wrong with it.
- **Scrambler:** a module between the station and the transmitter. Only radios with the same code hear the station. A Scrambler has a four-digit code, a Cipher has five letters and RSA uses a key card. Without the right code a Scrambler sounds like the real voice cut up and shuffled. It is the weak one: a changed client could get some of it back. A Cipher and RSA only send garble, never the real sound. Behind a receiver these modules open a scrambled signal again. Multiple rack encryption modules can be chained, and their order matters.
- **Interceptor:** a module that breaks a Scrambler or Cipher code without knowing it. Cable it between a receiver and a transmitter, like a Scrambler, and listen on the frequency of that transmitter. While it searches you hear more and more short pieces of the real sound between the garble, and at 100% all of it. RSA and chained codes stay garbled. It starts over when the signal stops or the code changes.
- **Range audio processors:** Compander, Noise Blanker and DSP modules in the audio line make a link lossless within 10%, 20% or 50% of its total range.
- **Link tester:** a module that plugs into the landline rack. **SCAN** finds other towers on a band, **PING** shows how strong the signal is both ways and what costs the most, **TRACE** follows a chain of repeaters and marks the weakest hop, and **AIM** beeps higher as the signal gets better. A tower only shows its name and distance when **ANSWER** on its landline rack is on, and it is off at first.
- **Playlists** from audio files with audio controls (Next/Previous, Loop modes, Shuffle). Everything is on the block: buttons, knobs and a screen. Right-click the slot on top to open the music folder. The patch cable goes in at the back.
- **Internet streams:** right-click the station's screen to add links to online radio streams and audio to listen directly within the game.
  
## Signals that follow the world
Your location matters. Various geological features affect signals differently.
- **Terrain:** hills and mountains block signals, and the ground the wave travels over is taken into account.
- **Buildings and materials:** stone, wood, glass, water and metal each block a different amount, and how much depends on the frequency. Water defaults to 4 dB per block at 100 MHz. A metal box made from blocks of iron works as a Faraday cage.
- **Reflections and multipath:** signals will bounce off the ground and buildings, reaching places a straight line can't.
- **Indoors vs. outdoors:** being in a building matters and how many paths of escape to open air play a role to signal quality.
- **Static:** signals get weaker progressivelly, adding hiss and break up instead of cutting out at once.
- **Signal meter:** a held radio shows the signal it receives as bars, or as a number in dB with `signalInDb` in the client config.
- **Doppler:** fast-moving radio signals shift in pitch.
- **Band plan:** AM broadcast, FM broadcast, aviation AM and marine FM, with radios and screens showing the mode and switching between kHz and MHz.

## AM and FM range
The two broadcast bands behave differently, like real radio.
- **FM and up** travel in straight lines. The world curves away like a small planet (configurable), so even towers on mountains lose sight of each other after a few kilometres. Two 32-block towers on shielded cable link up to about 1,500 blocks apart, so 6 to 8 of them can relay across roughly 10 km. Handhelds reach each other at about 250 blocks.
- **AM** follows the ground instead, fading with distance, and lower frequencies carry further. An AM station can be heard from thousands of blocks away.
- **Antenna size matters on AM.** AM goes from 530 to 1700 kHz. An AM antenna works best a quarter wave tall, about 50 blocks at 1000 kHz. Too short or too tall both lose a lot of signal when sending. The landline rack shows the best frequency for your tower. A handheld radio can listen to AM stations but can't send on AM.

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
- GeckoLib 4.9 or newer (4.x), on both the server and every client
- Optional: Sable, for radios and antennas on airships
