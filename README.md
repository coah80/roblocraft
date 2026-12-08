# Roblocraft

roblox in minecraft 1.21.1. you play as your roblox character and everything else is still minecraft. you can also import a roblox place and play it

![classic R6 and the settings preview](docs/screenshots/classic-preview.png)

## whats in it

- R6 and R15 avatars for every player
- your own roblox avatar from your username, layered clothing and animations included
- roblox places. import a .rbxl and its parts, scripts, guis, lighting, terrain, sounds, tools and npcs run in a minecraft world
- 2016 roblox movement and camera
- the classic gears. sword, rocket launcher, slingshot, superball, paintball gun, trowel and timebomb
- more classic catalog gears. gravity and speed coils, fuse bomb, dance potion, tripmine, darkheart, illumina, venomshank, hyperlaser gun, grapple hook, bloxy cola, pizza and witches brew
- classic food gears. turkey leg, taco, cake, cheezburger, chocolate milk, hot chocolate and ice cream
- roblox stud ore in stone and deepslate, a bit rarer than iron. mine it for studs, the roblox touch in every gear recipe
- explosions that blow blocks into physics parts
- kohls admin `:fly` and `:btools`
- F3X building tools with `:btools2`
- the 2016 UI and the 2026 one
- emote wheel
- forcefields, fire, smoke and sparkles
- roblox fire, roblox flint and steel and a roblox campfire
- mobs break apart when they die
- works with iris shaders

![sword](docs/screenshots/sword.png)
![rocket launcher](docs/screenshots/rocket.png)
![slingshot](docs/screenshots/slingshot.png)
![superball](docs/screenshots/superball.png)
![paintball gun](docs/screenshots/paintball.png)
![trowel wall](docs/screenshots/trowel.png)
![timebomb](docs/screenshots/timebomb.png)

## install

minecraft 1.21.1, fabric loader 0.19.5+, fabric api 0.116.17+1.21.1

drop `roblocraft-2.0.0.jar` and fabric api into your `mods` folder. for multiplayer the server needs it too

settings are the yellow noob head next to Options. F8 switches back to normal minecraft controls

## roblox places

you need the place file. in studio thats File > Save to File, on a place you own or an uncopylocked one

1. go to Singleplayer and hit Import Roblox place
2. pick the `.rbxl` or `.rbxlx`
3. name the world and import it

it makes a new world and runs the place in it. big places want more memory, and the import tells you when there isnt enough

some places use assets roblox only hands out with a key. you get a chat line saying how many were refused, and the open cloud key further down fixes it

to add a model or a script to a normal world, drop the `.rbxm` or `.rbxl` into `saves/<world>/roblocraft/import`. `roblocraft/plugins` in the game folder does the same for every world

### on a server

import the place in singleplayer, then use that world folder as the servers world. new players start in adventure like they do in singleplayer. ops can run code on the server with `/lua`

## minecraft controls

| key | what it does |
| --- | --- |
| E | minecraft inventory and crafting |
| left click | mine the block under the cursor |
| right click | use an item or place a block |
| ` | backpack |
| . | emote wheel |
| V | self view |
| F7 | roblox UI or minecraft UI |
| F8 | vanilla mode |

## crafting

### sword

![sword recipe](docs/recipes/sword.png)

### rocket launcher

![rocket launcher recipe](docs/recipes/rocket_launcher.png)

### slingshot

![slingshot recipe](docs/recipes/slingshot.png)

### superball

![superball recipe](docs/recipes/superball.png)

### paintball gun

![paintball gun recipe](docs/recipes/paintball_gun.png)

### trowel

![trowel recipe](docs/recipes/trowel.png)

### timebomb

![timebomb recipe](docs/recipes/timebomb.png)

### gravity coil

![gravity coil recipe](docs/recipes/gravity_coil.png)

### speed coil

![speed coil recipe](docs/recipes/speed_coil.png)

### fuse bomb

![fuse bomb recipe](docs/recipes/fuse_bomb.png)

### dance potion

![dance potion recipe](docs/recipes/dance_potion.png)

### subspace tripmine

![subspace tripmine recipe](docs/recipes/subspace_tripmine.png)

### darkheart

![darkheart recipe](docs/recipes/darkheart.png)

### illumina

![illumina recipe](docs/recipes/illumina.png)

### venomshank

![venomshank recipe](docs/recipes/venomshank.png)

### hyperlaser gun

![hyperlaser gun recipe](docs/recipes/hyperlaser_gun.png)

### grapple hook

![grapple hook recipe](docs/recipes/grapple_hook.png)

### bloxy cola

![bloxy cola recipe](docs/recipes/bloxy_cola.png)

### pepperoni pizza

![pepperoni pizza recipe](docs/recipes/pizza.png)

### witches brew

![witches brew recipe](docs/recipes/witches_brew.png)

### turkey leg

![turkey leg recipe](docs/recipes/turkey_leg.png)

### taco

![taco recipe](docs/recipes/taco.png)

### cake

![cake recipe](docs/recipes/cake.png)

### cheezburger

![cheezburger recipe](docs/recipes/cheezburger.png)

### chocolate milk

![chocolate milk recipe](docs/recipes/chocolate_milk.png)

### hot chocolate

![hot chocolate recipe](docs/recipes/hot_chocolate.png)

### ice cream

![ice cream recipe](docs/recipes/ice_cream.png)

### block of studs

![block of studs recipe](docs/recipes/stud_block.png)

### roblox flint and steel

![roblox flint and steel recipe](docs/recipes/roblox_flint_and_steel.png)

### roblox campfire

![roblox campfire recipe](docs/recipes/roblox_campfire.png)

### recipe book

![recipes unlocked after picking up a stick](docs/recipes/recipe-book.png)

btools and F3X are creative only

## your roblox avatar

type your roblox username in the settings. without a key you get your body colors and older items. for your full outfit you need a free open cloud key

1. go to [create.roblox.com/dashboard/credentials](https://create.roblox.com/dashboard/credentials)
2. hit Create API Key and name it whatever
3. add Legacy Assets with the `legacy-asset:manage` scope, nothing else
4. copy the key into the settings and hit Test Key

the key stays on your PC and only gets sent to roblox

on a server everyone sees your full outfit, even players with no key of their own

## settings

![avatar settings](docs/screenshots/settings-avatar.png)
![gameplay settings](docs/screenshots/settings-gameplay.png)
![graphics settings](docs/screenshots/settings-graphics.png)
![api key tutorial](docs/screenshots/settings-api-key-tutorial.png)

## building

```sh
./gradlew build
```

needs java 21

## credits

not affiliated with roblox or mojang. roblox assets belong to roblox corporation. my code is GPL-3.0
