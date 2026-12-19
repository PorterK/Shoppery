# Shoppery

A Paper plugin for **Minecraft 26.4.1**: run your own cozy little shop. Build it however you like, put anything you want on the shelves, open up, and villager customers come in. They browse, pick things up, carry them to your register and **pay in real resources** (copper, iron, gold, emeralds, diamonds or netherite) that land in your register chest.

Perfect for all those random things you fish up.

## Download

**[⬇ Shoppery.jar (latest build)](https://github.com/PorterK/Shoppery/releases/download/latest/Shoppery.jar)**

Drop it into your server's `plugins/` folder and restart. You need Paper 26.4.1 running on Java 25.

## Setting up a shop

1. **Build your shop.** Any size and style you like, with walls, a counter, a door and some decorations.
2. **Stand in the middle and run `/shop create <name>`**, e.g. `/shop create Kendra's Cozy Corner`. The shop covers 8 blocks in every direction from where you stand. You can check the edges with `/shop show` and change the size with `/shop size <radius>`.
3. **Stand at the entrance and run `/shop door`.** Customers arrive and leave here.
4. **Look at a chest or barrel and run `/shop register`.** Customers bring their payment here, and the resources drop into it. Anything stored in the register is never sold.
5. **Stock up.** Put items in **shelves** (the wooden shelves that show off three items), **chests** or **barrels** anywhere inside the shop. Everything in them is for sale.
6. **Open up** with `/shop open`, or hang a sign (see below).

## Customers

While your shop is open and someone's nearby, a villager customer wanders in every 25 to 90 seconds (at most 3 at a time). Each customer:

- comes in the door (they can open wooden doors and gates) and walks over to a shelf, chest or barrel that has something in it. Shelves catch their eye more often.
- browses for a few seconds, then either picks something up (you'll see it in their hand) or moves on to another shelf
- walks to the register, pays, and sometimes goes back for one more thing
- heads back out the door

Things don't all sell at once. Each item has its own chance of being picked:

- **Food sells fastest**, then cheap knick-knacks. Expensive treasures wait for the right customer.
- **Price matters.** Overpriced items sit on the shelf much longer, and bargains fly off it.

Customers can't be hurt and won't trade. Right-click one to say hello. When something sells, you get a message in chat, like *Mabel bought 2× Cooked Salmon for 2 Iron at Kendra's Cozy Corner!*

Want to see it happen right now? `/shop invite` calls in a customer straight away.

## Prices

Every item gets an automatic price based on what it's worth, so you can just stock up and open. To set your own price, hold the item and type, for example:

```
/shop price 3 iron
/shop price 1 diamond
/shop price auto      (back to the automatic price)
```

You can price with **copper, iron, gold, emerald, diamond or netherite**. Prices apply to every item of that kind in your shop. `/shop prices` lists everything on your shelves with its price.

## The OPEN/CLOSED sign

Write `[Shop]` on the first line of a sign inside your shop. It turns into a sign showing your shop name and **OPEN** or **CLOSED**. Right-click it to open or close the shop. You can hang as many as you like. When you close, anyone browsing heads home, and anyone already carrying something still pays first.

## Keeping it safe

Only you (and helpers you add with `/shop trust <player>`) can open the shop's shelves, chests, barrels and register, or break them. If the register ever fills up, the extra payment is kept safe for you. Pick it up with `/shop collect`.

## Commands

| Command | What it does |
|---|---|
| `/shop create <name>` | Makes a shop around where you're standing |
| `/shop door` | Customers come in and leave where you're standing |
| `/shop register` | The chest or barrel you're looking at becomes the register |
| `/shop open` / `/shop close` | Opens or closes the shop |
| `/shop price <amount> <resource>` | Sets the price of the item in your hand |
| `/shop prices` | Shows what's on the shelves and what it costs |
| `/shop stats` | Shows customers, items sold, takings and best sellers |
| `/shop invite` | Calls in a customer right now |
| `/shop show` | Outlines the shop with particles |
| `/shop size <radius>` | Makes the shop bigger or smaller |
| `/shop trust <player>` / `untrust` | Adds or removes a helper who can stock the shop |
| `/shop collect` | Picks up payments that didn't fit in the register |
| `/shop rename <name>` | Renames the shop |
| `/shop delete` | Stops it being a shop (your blocks and items stay) |
| `/shop list` | Lists every shop on the server |
| `/shop reload` | Reloads config.yml (ops only) |

`/shoppery` works as well as `/shop`. Everyone can run shops (`shoppery.use`). Ops (`shoppery.admin`) can manage any shop and skip the 3-shop limit.

## Configuration

`plugins/Shoppery/config.yml` controls how far shops reach, how often customers come, how picky they are, how fast they walk, the shop limit and server-wide price tags. Every setting is explained in the file.

## Building

```sh
./gradlew build    # needs JDK 25 → build/libs/Shoppery-<version>.jar
```

GitHub Actions builds every push and tests it on a live Paper 26.4.1 server: it builds a little shop, sends in a customer, and checks that they buy something and pay at the register. Pushes to `main` update the **latest** release. Pushing a tag like `v1.0.1` creates a versioned release.
