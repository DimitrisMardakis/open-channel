# Open Channel

**Realistic radio for Simple Voice Chat.** Talk to friends over handheld radios, build towers to reach further, run your own radio station and link it all together across the world.

Open Channel is an addon for [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) on NeoForge 1.21.1. Hills, walls, distance and the equipment you build decide who hears you and how well.

> was lowkey built for the portolan modpack but we decided it was good enough to be its own standalone mod

Expect bugs and back up your worlds. Some things can still change or be rebalanced.

---

## Start with a handheld
Take two handheld radios, tune them to the same FM frequency and talk like you always do in voice chat. They work from anywhere in your inventory and reach about 250 blocks on open ground.

Hold one up close to use its knobs, buttons and presets. Its switch lets you listen on one frequency and talk on another, so one radio is enough to use a repeater.

While you talk, the radio also picks up players and placed radios close to you. Too close to a radio that plays your own voice, it echoes and howls.

There is also a radio block that plays its frequency to everybody nearby, handy for a base or a shop.

## Build towers to reach further
Stack a lattice tower, run cable down it and connect it to a rack. The modules you plug in decide what the tower does:
- **Transmitter:** sends, for example your own station.
- **Receiver:** listens.
- **Receiver cabled into a transmitter:** repeats. A row of repeaters carries a voice across the map.

More modules let one tower send and listen at the same time, or carry several stations at once.

**Pick the right antenna.** Dipoles and collinears cover all sides. Sector panels, Yagis and log-periodics reach further in one direction. Hold right-click on a panel or a Yagi and drag to aim it.

**Plan it first.** The drafting table shows a map of the land you have explored, which towers would reach each other and where a handheld would hear them.

## Run a radio station
- Play your own MP3 and WAV files, with a track list, loop and shuffle.
- Add links to internet radio streams.
- Send on up to 4 frequencies at once, for example on FM and AM.

## Choose between AM and FM
- **FM** sounds full and clear, but travels in straight lines. Hills and the curve of the world stop it.
- **AM** sounds narrow and crackly, but follows the ground and can be heard thousands of blocks away. The height of the tower has to fit the frequency, and handhelds can practically only listen.

There are aviation and marine bands too.

## Keep it private, or listen in
Anybody on your frequency can hear you, unless you use a code:
- **Scrambler:** four digits, quick to set up and quick to break.
- **Cipher:** five letters, takes hours to break.
- **RSA:** uses a key card and can't be broken.

An **Interceptor** breaks Scrambler and Cipher codes, so change yours now and then.

## Signals follow the world
- **Terrain:** hills and mountains weaken signals or block them.
- **Buildings:** glass, wood, stone, water and metal each block a different amount. A closed box of iron blocks is a Faraday cage.
- **Reflections:** signals bounce off the ground and buildings and reach places a straight line can't.
- **Static:** a weak signal hisses, crackles and breaks up instead of just cutting out.
- **Doppler:** the sound shifts in pitch when a radio moves fast.
- **Lightning:** a strike can take down your whole tower, so put a surge protector on it.

## Hands-on equipment
Radios, racks and stations have real knobs, buttons, lamps and meters that you use right on the block. You plug in the cables yourself, and can hang them over anchors and colour-code them using carpets.

## Airships
Yes it works natively with **Sable** and mods built on it. Range and height update as the ship flies, and its antennas turn with it. You can now crash your car spectacularly with your music in the background.

## Made for servers
Only the parts of the network that changed are worked out again, and expensive checks are cached and spread over time. In depth config allows for a multitude of balance changes and requirements to suit any playstyle.

---

## Planned
- **Bigger AM antennas**, with ground radials and several towers dictating shape and where the signal goes.
- **In-game guide**, showcasing each block's function and featuring ready-made examples for everyday use.
- **Alternative models and textures** to fit a variety of different builds and settings.

---

## Requirements
- NeoForge 1.21.1
- Simple Voice Chat, on the server and every client
- GeckoLib 4.9 or newer (4.x), on the server and every client
- Sable is optional
