# Minecraft Whitelist Plugin

## Build

Run `./gradlew build`. Install only the combined distributable:

`build/libs/mc-whitelist-plugin.jar`

The jar contains both the Paper `plugin.yml` entrypoint and the Velocity
`velocity-plugin.json` entrypoint. Install the same jar in the plugin folder of
either platform. The Gradle modules are:

- `common`: shared database and player identity support
- `velocity`: Velocity entrypoint and commands
- `paper`: Paper entrypoint and commands
- `distribution`: combined plugin jar

The `paper/build/libs/*-module.jar` and `velocity/build/libs/*-module.jar` files
are development module outputs, not standalone installable plugins.

For Velocity development, run `./gradlew runVelocity`.

## Shared MySQL/MariaDB database

Install the combined jar on the Velocity proxy and every Paper backend. Both
platforms connect directly to the same MySQL or MariaDB database, so commands
such as `/wh enable` also work from the Paper console and take effect on Velocity.
The proxy reads the same database when checking player logins.

On first start, each plugin creates a `config.yml` in its own plugin data
directory. Set the same values in the Velocity and Paper files:

```yaml
database:
  url: "jdbc:mariadb://database-host:3306/mc_whitelist"
  username: "whitelist_user"
  password: "your-secret"
```

The default files have blank credentials; edit both before starting the plugins.
Run `/wh reload` on the proxy or a Paper server after changing the config to
reload it and reconnect to the database. `/wh restart` only restarts the current
database connection without reloading the config.

The MariaDB JDBC driver also connects to MySQL servers using this URL scheme.
Create the database and a dedicated user before starting the plugins. The user
needs `SELECT`, `INSERT`, `UPDATE`, `DELETE`, and `CREATE` privileges on the
database so the plugin can create its tables. Keep the password out of source
control. The plugin will not start if the database settings are blank or invalid.

Customize the proxy's join-denial text in its `config.yml`:

```yaml
messages:
  not-whitelisted: "<red>Du stehst nicht auf der Whitelist, <player>!</red>"
```

The message uses MiniMessage formatting and supports the `<player>` placeholder.
Only the Velocity config controls the denial message shown when a player joins.
An existing config without a `messages` section gets the default section appended
on startup.

The previous local SQLite files are not imported automatically. Back up or
export any existing whitelist entries before switching the servers to the new
database.
