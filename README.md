# i-Wish Client

Desktop client for i-Wish, our ITI Java project. You add friends, make a wish list, and chip in with friends to buy each other the things on their lists.

Server repo: https://github.com/i-Wish-ITI/I-Wish-Server

## Team

- Mazen Tamer
- Ahmed Elsayed
- Zahira Hamza

## How to run

You need JDK 17 or newer.

1. Start the server first (see the server README) and note the address at the top of its window.
2. Open this project in NetBeans and press Run, or run `mvn javafx:run` in the project folder.
3. At the bottom of the sign in screen type the server's IP address, keep port 5005, and press Test. It should say Connected.
4. Sign in with a demo account (for example zeinab@mail.com, password `Password1`) or press Create account.

To run it without NetBeans, build the JAR with `mvn -Pjar package` and start it with:

```
java -jar target/iwish-client.jar
```

The JAR works on Windows, Linux and Apple silicon Macs.

On the same PC as the server you can use 127.0.0.1 as the address. From another network, run `ngrok tcp 5005` on the server PC, press ngrok on the sign in screen and paste the tcp:// address (see the user guide). An account can only be signed in on one PC at a time.

## How to use

1. Add friends from Friends, Add a friend. They have to accept first.
2. Open a friend's wish list and chip in on a wish with any part of its price.
3. Plan the gift with the others in the wish's secret plan. The owner can't see it.
4. When the full price is collected, the owner gets an alert with a short video.

The [user guide](docs/USER_GUIDE.md) explains every screen.

## Docs

- [User guide](docs/USER_GUIDE.md)
- [Protocol](docs/PROTOCOL.md)
- [UI design (Figma)](https://www.figma.com/design/umRQy0HzjRYmX1gEDEaNod)
- [Trello board](https://trello.com/b/ArCRdyE9/iti-java-project)
