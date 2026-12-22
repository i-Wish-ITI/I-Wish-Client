# i-Wish user guide

## Connect and sign in

![Sign in](images/sign-in.png)

1. Ask for the server's address. It is at the top of the server window.
2. At the bottom of the sign in screen keep IP selected, type the address, keep port 5005 and press Test. Wait for Connected.
3. Type your email and password and press Sign in.

The address is saved on your PC, so you only type it once.

### From another network (ngrok)

If your PC is not on the same network as the server, the server PC can share it with ngrok:

1. On the server PC, start the server, then run `ngrok tcp 5005`. It needs an ngrok account.
2. ngrok shows an address like `tcp://0.tcp.eu.ngrok.io:12345`. Send it to the others.
3. On your PC press ngrok at the bottom of the sign in screen, paste the address and press Test.

![Sign in with ngrok](images/sign-in-ngrok.png)

Only the tcp:// address works. An https:// link from `ngrok http` will not connect. The address changes every time ngrok starts again, so paste the new one. To go back, press IP.

If you don't have an account, press Create account. You need a full name, an email and a password of at least 8 characters. The birthday is optional.

![Create account](images/register.png)

## Friends

- Press Friends, then Add a friend. Type at least 2 letters of a name or an email and press Add next to the person. It changes to Pending until they accept.
- When someone adds you, you get an alert. Open Friends, then Requests, and press Accept or Decline.
- Pick a friend from the list to see their profile and wish list. The Message button opens a chat with them.
- The button with the two people on a friend's profile removes them, after asking you first.

## My wishes

![My wishes](images/my-wishes.png)

1. Press My wishes, then Add a new wish.
2. Search the catalog or pick a category, and click the item you want.
3. Add a note for your friends if you like, for example a colour, a size or a link.
4. Press Save wish.

![Add a wish](images/wish-editor.png)

Each wish shows how much is collected and how much is left. You never see who chipped in or how much each one paid.

- Edit opens the same form. You can change the price and the note. The price can't be less than what is already collected.
- The bin button deletes a wish, after asking you first. A wish that friends already chipped in on can't be deleted.
- You can't add the same item twice.
- When a wish is fully funded, Edit changes to Watch video.

## Chip in on a friend's wish

1. Open a friend and press See all wishes.
2. Press Chip in on a wish, choose an amount or type one, and press Chip in.
3. To plan the gift with the others, press the lock next to the wish. This adds you to its secret plan.

The smallest amount is 5% of the price and never less than EGP 10. You can't pay more than what is left. It is only a pledge, no real money is paid.

The others who chipped in get an alert each time the total goes up. The owner of the wish gets nothing until the gift is complete.

## Chats and secret plans

![Chat](images/chat.png)

Press Chats. Your friends are at the bottom of the list, pick one to talk to them. The old messages are saved on the server and load when you open the chat.

![Secret plan](images/secret-plan.png)

Secret plans are at the top of the list, one for each wish you joined. You can chip in from there too. Every friend in the plan sees the messages and how much is collected. The owner of the wish never sees the plan.

## Alerts and the gift video

Press Alerts to see your friend requests, the progress of the gifts you chipped in on, and the gifts that are complete.

When your own wish is complete, a green card shows at the top of Alerts. Press Watch video to see the video and who bought the gift, then Say thank you in chat.

## Profile and settings

![Profile](images/profile.png)

Press your name at the bottom left. Here you can change your name, birthday, avatar and password, turn the alert sound on or off, and hide that you are online. Server connection has the same IP or ngrok choice as the sign in screen. The sign out button is next to your name.

## If something goes wrong

| You see | Do this |
|---|---|
| Can't reach the server | Check the address and the port, and that the server says RUNNING. Both PCs must be on the same network, or use ngrok. |
| That is a web link | You pasted an https:// link. Start ngrok with `ngrok tcp 5005` and paste the tcp:// address. |
| This account is already signed in on another computer | Sign out on the other PC first. If that PC lost its network, wait 15 seconds and try again. |
| The server was stopped | Wait until the server is started again, then sign in. Nothing is lost. |
| There is already an account with this email | Use Sign in, or another email. |

## The server window

![Dashboard](images/server-dashboard.png)

Start server and Stop server are at the top right. The address the clients need is next to them.

![Clients](images/server-clients.png)

Clients shows who is connected and who has registered. Kick disconnects a client.

![Catalog](images/server-catalog.png)

Catalog shows the items people can wish for. To add one, fill in the name, category and price on the right and press Add item. Choose picture adds a PNG or JPG photo to the item, and the pen on a row lets you change it later. Import from web adds products from a web service with their pictures. It needs internet on the server PC, and pressing it again only adds new ones.
