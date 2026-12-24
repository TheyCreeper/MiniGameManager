# MiniGameManager

MiniGameManager queues parties and starts games supplied by other plugins on the
same Paper server. Game plugins register themselves; the manager does not need
to depend on or name each game plugin in its code.

## Setup

Install PartyLib, MiniGameManager, and the game plugins. Configure the shared
database in `plugins/PartyLib/config.yml` and `queue-countdown-seconds` in
MiniGameManager's config. All plugins use the same MySQL database or
`plugins/PartyLib/parties.db` when MySQL is disabled. Create the MySQL database
before starting the server.

Existing MiniGameManager and game-plugin database settings are no longer used.
Back up and migrate their data into the shared database before switching;
separate SQLite files and MySQL databases are not migrated automatically.

Register each game and
its maps using `/addgame <game-id>` and `/addmap <game-id> <map-name>`, then
use `/editmap <game-id> <map-name>` to build the map. The game ID must match
the ID registered by the game plugin. Map names identify the game-specific map
settings as well as the manager's map.

Players use `/queue <game-id>`. Party members are taken from PartyLib; players
without a party can queue alone. Everyone in the party must be online and have
room in the same queue. Requeueing removes party members from their current
games when those providers support leaving early; this can affect the outcome
of an ongoing game. The manager selects a random map when the queue is created;
everyone joining is sent to its copied world's lobby spawn. A sidebar shows
the map, player count, and waiting or countdown status. Use `/queue leave`
to leave individually. The countdown starts when the provider's minimum player count is reached and the
provider is available, and resets if either condition stops being true.
Currently there is one waiting queue per game ID; a full queue rejects
additional parties. Disconnecting removes a player from the queue.

At the end of the countdown, the manager calls the game provider with the same
map and players. At completion,
the manager returns players to their previous locations. Return locations are
stored in the database so disconnected players can be returned on their next
join, including after a restart. The original world must be loaded. Waiting
queues themselves do not survive a restart. Finished games' copied worlds are
unloaded and deleted after players return; if unloading or deletion fails, an
error is logged and administrator cleanup may be required.
Players who disconnect during a game return to their previous location when
they rejoin and can then queue again.
The tab list shows players in the viewer's current world, without changing
in-world player visibility.

## Game plugin API

Compile against the MiniGameManager JAR without bundling it, and add
`depend: [MiniGameManager]` to the game plugin's `plugin.yml`. For example:

```groovy
dependencies {
    compileOnly files('libs/MiniGameManager-1.0.jar')
}
```

Implement `MiniGameProvider` and register it in the game plugin's `onEnable`:

```java
MiniGameManager.getInstance().registerGame(this, new MyGameProvider());
```

The provider supplies a unique lowercase ID (`a-z`, `0-9`, `_`, `-`; `leave`
is reserved), minimum
and maximum player counts, and whether it can accept another session. Its
`start` method receives a `GameSession` containing the session ID, game ID,
configured map name, copied `World`, and immutable player UUID snapshot. The
manager has already run the countdown; start the game immediately. The provider
owns game-specific setup, rules, disconnect handling, and cleanup.
To allow parties to requeue while a session is running, override
`canRemovePlayer()` and `removePlayer(session, player)` to restore the
player's game-specific state and remove them from the game. Removal may finish
the session.
The optional `queueSpawn(mapName, world)` method can specify a lobby spawn in
the copied world; its default uses the world's spawn location.

After cleanup, call `session.finish()` to return the players and release the
session. The manager calls `stop` when a provider is disabled or a start
fails; `stop` must tolerate a partially started game. `start` must also undo
any game-specific changes if it throws. Calls to the API, including `finish`,
must run on the server thread. Registration is removed automatically when the
owning plugin disables; a plugin can also call
`MiniGameManager.getInstance().unregisterGame(this, gameId)`.

The API is for plugins on the same server, not proxy/server-to-server messaging.
