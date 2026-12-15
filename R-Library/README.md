# R-Library

R-Library is a Java client-server library management application. It combines a Swing graphical client and a command-line client with a server that handles account sessions, book-related operations, book clubs, lending, fundraising, comments, and notifications.

This repository contains the Java source code and the seed book catalogue.

## Features

- **Client-server architecture:** clients communicate with the server over TCP and UDP sockets.
- **Two client interfaces:** a Java Swing GUI and an interactive CLI.
- **Account and session management:** registration, login, logout, and token-based sessions.
- **Library operations:** browse the book catalogue, purchase books, and submit reading progress.
- **Book clubs:** create clubs, request to join, accept or reject requests, and manage members.
- **Community features:** club comments and notifications.
- **Fundraising:** create book-funding campaigns and contribute donations.
- **Book lending:** lend books to other users with scheduled return handling.
- **Persistence:** SQLite stores comments; serialized backups persist application state between server runs.
- **Seed catalogue:** `books.json` provides the initial book catalogue.

## Technology

- Java 8+
- Java Swing
- TCP sockets and UDP datagrams
- SQLite via Xerial SQLite JDBC
- Maven
- A lightweight JSON parser included in the source tree

## Project structure

```text
R-library/
├── books.json
├── pom.xml
└── src/
    ├── client/
    │   ├── ClientApp.java
    │   ├── ClientCLI.java
    │   ├── ClientGUI.java
    │   └── ClientListener.java
    ├── server/
    │   ├── BackupService.java
    │   ├── DatabaseManager.java
    │   ├── FundraiserService.java
    │   ├── LendService.java
    │   ├── ServerApp.java
    │   ├── ServerTCP.java
    │   ├── ServerUDP.java
    │   └── SessionManager.java
    └── shared/
        ├── JSON.java
        ├── Model.java
        └── Protocol.java
```

## Requirements

- JDK 8 or later
- Apache Maven 3.6+

Check the installed versions:

```bash
java -version
mvn -version
```

## Build

Run from the repository root:

```bash
mvn clean package
```

## Run locally

Start the server in the first terminal:

```bash
mvn exec:java -Dexec.mainClass=server.ServerApp
```

Start the client in a second terminal:

```bash
mvn exec:java -Dexec.mainClass=client.ClientApp
```

The client defaults to `127.0.0.1`. In a graphical desktop environment, it prompts you to choose the GUI or CLI. To start the CLI directly:

```bash
mvn exec:java -Dexec.mainClass=client.ClientApp -Dexec.args="--cli"
```

The server listens on TCP port `18080` and UDP port `18081`, as defined in `shared.Protocol`.

## Runtime data

When the server starts, it creates or uses the following files in the working directory:

- `database.db` — SQLite database used for club comments.
- `backup.ser` — serialized application-state backup.
- `backup.ser.tmp` — temporary backup file used during backup writes.

These files are intentionally excluded from Git because they may contain user-generated or account-related data. A fresh checkout starts with an empty application state and loads the public seed catalogue from `books.json`.

## Security note

This is an educational project, not a production-ready service. The current clients hash passwords with SHA-256 before sending them, but the network protocol does not use TLS and the server does not use a modern adaptive password-hashing scheme. Do not use real passwords, expose the server to the public internet, or store real user data with this version.

## Current testing status

The source has been compiled with Java 8 language compatibility and the server has been smoke-tested locally. The repository does not currently include an automated test suite.
