# Changelog

Newest first. The app is built automatically and published as `i3-dash.apk` on the
[`i3dash-latest` release](https://github.com/uknsaunders/idash/releases/tag/i3dash-latest), so the date below is when each change was made.

## 23 December 2026, a review: clearer screens and a dozen fixes

Screens
- **One style everywhere:** Navigate, Call, Music, Phone apps and Settings all use the same big buttons, and each kind of thing keeps one colour on every screen. Home has the same coloured icons.
- **Easier to read:** the greys are stronger and small text is larger. Panels are solid instead of a blur of the car behind them.
- **The top line says where you are and what the knob does now** ("Music › Radio, 2 of 10"), instead of repeating the title and telling you to press for options that are already open.
- **Radio and Podcasts:** the way back is a small button beside the heading, not a tile on a row of its own, so two rows of stations fit.
- **Call:** missed callers, favourites and recent people are one press away. It starts on Speak a name, so a double press can't ring anyone.
- **Alerts:** opens straight onto your messages, with who, what and when. **Car checks** has a tick or a warning for each reading.
- "Listening" and "Loading" can be cancelled.

Fixes
- **Range on Home was wrong:** the car sends miles, and Home converted them again (86 miles showed as 53). It now matches the Car page.
- **Car average** showed kWh/100 km beside miles. It now shows mi/kWh.
- **Tyres:** the i3's rear tyres run at a higher pressure than the front, which counted as "uneven". Left is now compared with right. A cold battery is no longer a warning.
- **A message you'd cleared on the phone popped up again as new**, and yesterday's messages counted on the Alerts badge.
- **The first spoken direction could be lost** when it came straight after "Navigating to...".
- **Slow lookups were thrown away after 20 seconds.** They now get up to 100.
- **Car warnings** were lost if a list was open, and hidden behind Home.
- **The 6-hour cut-off:** without the Nearby devices permission, i3D's service ran as a type Android stops after 6 hours a day. It no longer does.
- **Connection log:** starts where the car doesn't answer MyBMW at all are now summed up too. On 3 December they filled the log.
- Contacts are read every 5 minutes instead of every 15 seconds, and the map isn't redrawn while it's covered.
- The simulator tests are now kept in tools/simulator/tests.

## 5 December 2026, i3D on the screen when MyBMW announces the car

- **What the 5 December log showed:** MyBMW's link worked for 11 minutes and i3D read the car's details, but i3D never started on the car screen. MyBMW 6.11 names the brand "BMW" in capitals, and the check that starts the car apps compared it exactly with "bmw". So whenever MyBMW announced the car before i3D's own check, only the car's details were read. Upstream AAIdrive has the same check. The brand is now compared ignoring case.

## 29 November 2026, a shorter log when the car is stuck

- **What the 18:24 log showed:** for 15 minutes MyBMW's link reached ATTACHED and never WORKING. The car did the handshake, then didn't even acknowledge MyBMW's sign-in, and MyBMW gave up after 10 seconds, about every 19 seconds. Each try wrote 8 to 10 lines, so 15 minutes of it pushed the earlier, useful lines out of the log.
- **Now:** after three failed starts in a row, the phone shows what to try (restart the car's screen by holding the volume knob for 30 to 60 seconds until it goes blank), and the log sums the failures up every 5 minutes instead of writing each one. It notes when MyBMW's link works again and after how many tries. Each time the link drops, the log also says how many bytes the car never acknowledged and what buffer size the car gave, to show whether the car stopped reading altogether.

## 29 November 2026, ATTACHED isn't working after all

- **The 18:09 log had a good start in it:** MyBMW's link went on to WORKING and carried 30 KB each way. In the failed ones it stops at ATTACHED and the car never answers. So i3D waits for WORKING again, as in build 78.

## 29 November 2026, what MyBMW's link reports showed

- **The 16:41 log settled it:** with i3D not touching the link at all, MyBMW 6.11.3 brought its link up (handshake, then ATTACHED), sent the car about 6 KB, got nothing back, and dropped the link 10 seconds later, every 19 seconds. So the failed starts are between MyBMW and the car, not i3D.
- **ATTACHED counts as up:** this MyBMW never says WORKING, so i3D no longer holds off for 20 seconds when the link says ATTACHED.

## 29 November 2026, buttons, Messages, Music, Journey and Settings

- **Navigate is big buttons:** three across and two down, each with its own coloured icon (Home, Work, saved places, Speak, Type, chargers in green, toilets, recent places), turning the knob scrolls for more. It still starts on Home.
- **Messages:** the phone's notification reader shut itself down 30 seconds after the car disconnected, and nothing in i3D started it again, so Alerts stayed empty and no messages were kept between drives. It now keeps running, and i3D starts it whenever it connects to the car.
- **Music is a fixed screen of eight buttons at most:** Home, Speak, Radio, Podcasts, the two last things you played, Now playing and Phone apps, all on screen with no scrolling. Radio opens straight onto stations (yours, lately played, then stations near you), Podcasts straight onto shows (carry on, yours, then the UK top shows). Speak searches radio stations and podcasts together. Video, when there is any, is on the Music screen if there's room, otherwise under Phone apps.
- **Journey:** no more repeated title. Three views along the top, changed by turning the knob: Last 30 days (cost, distance, pence per mile, efficiency, energy, journeys), Efficiency (a labelled chart of the last 14 days with day letters, values and the average line) and Recent trips. Each fits on the screen.
- **Settings:** Battery and Video are gone. A new Car checks card lists the high-voltage battery, 12 V battery, battery temperature, tyres, doors, boot and parking brake, each with a plain verdict. Anything wrong is marked, shown on the Settings card on Home, and pops up once while driving (a door open, the parking brake on).

## 29 November 2026, listening to MyBMW's own link reports

- **What the 11:36 log (build 74) showed:** the same failed start as before. MyBMW announced the car, the car didn't answer the first thing sent down MyBMW's link, and MyBMW took the link away about 8 seconds later, then again every 19 seconds. The starts that worked all had i3D's check sign in before MyBMW announced anything.
- **MyBMW's reports were being thrown away:** while it has a link to the car, MyBMW broadcasts the link's state about once a second ("WORKING" once data flows through to the car). The listener for these only took broadcasts from i3D itself, so Android never passed them on. Upstream AAIdrive has the same mistake. Now i3D hears them.
- **Now:** every change in MyBMW's link state goes in the connection log, with how many bytes the car has sent back, so a failed start shows whether MyBMW's link ever reached the car. While MyBMW says its link is still starting, i3D doesn't open a connection to it or sign in. It waits for MyBMW to say the link is working, for up to 20 seconds in case a newer MyBMW names its states differently. The 8-second settle from build 75 is counted from when the link starts working. While MyBMW says the link is working, i3D's 15-second check no longer opens a connection to it.
- **More in the connection log:** which MyBMW version is on the phone (MyBMW 5.6 to 5.9.2 is known to break the car's apps); when MyBMW announces the car, and when the link goes before i3D has signed in; how long the link was up when it dropped; and, when reading the car's details fails, how long it took and the underlying error (a time-out means the car never answered; a closed connection means the link went away mid-way). The log keeps 500 lines instead of 300.
- **Arriving beside the road:** pulling into the car park at the Radisson this morning, i3D said "Rerouting" and made a 40-yard route instead of saying you'd arrived, because the car was more than 50 m off the route's line. Now there's no re-route within 80 m of the destination, and being within 40 m of it counts as arriving. The arrival goes in the connection log, and a map that loads fine logs "map ready" instead of an empty "map:".

## 28 November 2026, giving MyBMW's link time to settle

- **What the 22:34 log showed:** with i3D's check no longer signing in, reading the car's details still stalled when MyBMW announced the car, and MyBMW then dropped the link itself. So the clash is with MyBMW's own start-up: every start that worked had i3D's check sign in and close before MyBMW announced anything; every one that failed had i3D signing in within a couple of seconds of MyBMW's announcement. AAIdrive already waited 1.5 seconds for the link to settle; on this phone and car that isn't enough.
- **Now:** when i3D's own check has just proven the link, i3D starts straight away as before. When MyBMW announces the car first, i3D waits 8 seconds before signing in, and after each start that drops within a minute it waits 15 seconds longer (up to a minute), instead of signing in again every time MyBMW re-announces. The connection log says how long it's waiting, and which port MyBMW announced.

## 28 November 2026, one sign-in at a time, again

- **The connection log showed the pattern:** every failed connection had MyBMW announcing the car ("Connected to the car (BMW)") while i3D's own check was still signing in, so two sign-ins overlapped and the car stopped answering both. Every good one had i3D's check finish and close first. Now i3D waits for its check to finish before starting, and the check no longer signs in at all once MyBMW has already announced the car.

## 28 November 2026, the letter wheel opens, and lookups that answer

- **Type a place opens the letter wheel:** the connection log showed i3D asking for it but the car never showing it. The car only changes screen during the knob press itself, and i3D was asking a moment later. Now the page tells the phone whenever Type a place is highlighted, and that press opens the letter wheel straight away.
- **Chargers, toilets and speed limits no longer wait on Overpass:** the OpenStreetMap lookup servers were timing out or failing all day. Chargers and toilets now come from Nominatim (OpenStreetMap's place search), and speed limits off a route from the Valhalla route server's map, with Overpass only as the fallback, and quicker to give up.

## 28 November 2026, six bigger cards, and the microphone

- **Home is your car plus six bigger cards:** Places, Call, Alerts, Music, Journey, Settings. Places takes over from Navigate and Chargers: saved places, speak or type a place, your starred chargers, the nearest charger, all chargers nearby, and toilets, in one list.
- **Voice from the car:** since Android 14, an app in the background only gets the microphone if its running service says it uses it, so the phone was recording silence while i3D ran in the background. The service now asks for the microphone. Android only allows that when the service starts with i3D open on the phone, so open i3D on the phone once after it starts. If it still hears nothing, the car now says so instead of "Didn't catch that", and the connection log records how loud the loudest sound was.

## 28 November 2026, a BMW i look

- **New look:** BMW i Blue throughout, on white cards over light grey by day and deep navy at night, with a thin blue lead line under the header like the car's own screen. The chosen card or row glows blue and lifts slightly, and menus slide in.
- **New home screen:** your car on a tall card (battery in large figures, charge bar, range and outside temperature) and a tall Navigate card that shows the next turn and distance while a route is running. Each other card previews something useful: missed calls, the last message and when, the artwork of what's playing, today's miles and cost, and your saved charger.
- **Fewer presses:** Music opens straight onto what's playing (Back goes to the music tiles); Navigate starts on Home when no route is running, so a usual trip is two presses from the home screen; the knob starts on Navigate.

## 28 November 2026, fixes from a drive

- **Car picture:** Settings › Car picture now shows every colour as a picture, starting with your own car. Turn the knob to look through them and press to choose.
- **Alerts keep the last day's messages:** before, the Alerts page only showed notifications still in the phone's notification shade, so anything read or swiped away on the phone vanished. The phone now keeps every message from the last 24 hours, including ones that arrived before the car was connected. Earlier ones can be read aloud; reply and clear stay for the ones still on the phone.
- **Public toilets:** if the OpenStreetMap lookup servers don't answer, toilets now come from Nominatim (OpenStreetMap's place search) instead.
- **Letter wheel:** opening it, and each search, now go in the connection log, to find out why typing a place doesn't work in the car.

## 27 November 2026, your own car and your own chargers

- **Your car:** the Car and Info screens show an i3 in your car's colours, Protonic Blue with a black bonnet and roof, drawn the same way as BMW's other colours. Settings › Car picture still cycles through BMW's colours, with yours as the last choice.
- **Nearest charger:** the first item in the Chargers menu, one press to drive there.
- **Your chargers:** pressing any charger now offers Drive here or Save to your chargers. Saved ones are listed next, nearest first, with a star, both in the menu and on the Chargers screen, with their points, power and free/in-use status when Open Charge Map has them.

## 27 November 2026, a tidier phone home screen

- **One setup checklist:** notifications, calls, voice, keeping i3D running, and the optional extra services, always shown with a count ("3 of 4 done"). Each step that's done turns green with a tick; the rest say what to tap. When everything's done the heading says "All set up".
- **Keep running on the drive:** a new step asks Android not to stop i3D to save battery, which can cut the car link mid-drive.
- **AAIdrive's own settings and car apps** are folded away under one **Original AAIdrive settings** tile at the bottom. i3D doesn't need any of them.

## 27 November 2026, a name and an icon of its own

- **i3D has its own icon:** a white gauge over "i3D" on blue, replacing AAIdrive's globe. The i3 Android Auto app gets a different one (a screen with "AA" on green), so the two can't be mixed up on the phone. Phones that colour their icons to match the wallpaper get a matching version too.
- **The connection notification** says i3D instead of AAIdrive.
- The i3 Android Auto app had been named "i3D" on the phone by mistake, so it looked like a second copy of i3D. It's now called i3 Android Auto.

## 27 November 2026, i3D and the Android Auto app take turns

- **Only one app signs in to the car:** i3D and the i3 Android Auto app both hear MyBMW when the car connects. If both sign in at the same moment, the car stops answering either of them, which is what the Android Auto app's connection log showed on 27 November. Now only one connects. The other writes "...is letting ... connect to the car" in its log and stays out of the way.
- **Choosing which:** when both are installed, both home screens have an **In the car** tile showing which one connects; tap it to swap. i3D keeps the choice and the Android Auto app asks it, so the two always agree. If the car is already connected when you swap, unplug the cable and plug it back in.
- **The original AAIdrive:** if it's still installed, the home screen and the connection log say so, because it also signs in at the same time. The tile opens its app settings to uninstall or force stop it.

## 27 November 2026, better routes and search

- **Routes from Valhalla:** routes now come from the Valhalla server that openstreetmap.org's own directions use, asked for on the phone with a time limit. If it doesn't answer, the OSRM servers give a plain route as before. Each answer goes in the connection log.
- **Speed limits come with the route:** while navigating, the limit for each stretch of road is part of the route, so i3D no longer looks it up every few seconds (the lookup servers had started turning it away). Off a route, lookups are less frequent and back off if refused. Jersey roads tagged with just a number are read as mph.
- **Lane arrows:** before a junction the turn box shows the lanes, with the ones to be in lit.
- **Spoken directions:** the route's own directions in British English ("In 300 yards, turn right onto..."), each said once at the right distance.
- **Other routes:** near the start of a route, the Navigate menu has Other routes, with each one's time and how much longer it is.
- **Re-routing:** leaving the route while driving gets a new one, asked for facing the way the car is going so it doesn't start with a U-turn. i3D says "Rerouting" (at most once a minute) and doesn't repeat the opening direction.
- **Arrival card:** when you get there, a card shows the distance, time, battery used and cost. The knob closes it.
- **Letter wheel:** Home, Work, saved and recent places are listed before you type, and one or two letters narrow them straight away. From three letters, places are suggested as you type by Photon (made for search-as-you-type), nearest the car first; Nominatim's rules don't allow that use, which may be why typing found nothing before. A place chosen there is said aloud and added to recent places.
- Not yet tried in the car.

## 23 November 2026, simpler music and a driving view

- **Music is a few big tiles:** Radio, Podcasts and Phone apps, with Now playing at the bottom left (showing its picture). Each one opens to a short list of its own: Radio has Speak a station, Near you, UK top, Genres, then Your stations and Recently played once you have some; Podcasts has Speak a show, UK top shows, then Carry on and Your shows. The phone's own music apps sit under Phone apps, and that tile only appears once the phone has given permission to see them.
- **"Nothing playing" while a station played:** the car now hears about i3D's own radio and podcasts straight from its player, so Now playing and the Music panel beside the map show the station or episode, with its picture.
- **The route line stays:** the Navigate menu used to open with Stop navigation highlighted, so a quick press to get back to the map ended the route. It now opens on Back to the map. The route line is also put back if the map's day and night colours change.
- **Now playing from navigation:** during a route, the Navigate menu has Now playing as its second choice.
- **Driving view:** the map faces the way the car is moving, tilted, with the car low in the middle of the screen. If the car doesn't send a heading, it is worked out from the last 10 metres of driving.
- **Search and voice write to the connection log:** typing a destination with the knob now waits until you pause and have at least three letters, and each search, and each time the microphone hears something (or fails to), goes in the connection log, to find out why these haven't worked in the car.
- Not yet tried in the car.

## 17 November 2026, one connection at a time

- **The check connection closes once the car is found:** the connection log showed the car accepting the first sign-in, then the link through MyBMW locking up as soon as a second connection opened beside it. The check that finds the car now closes its own connection straight away, and watches the link by whether its port is still open (every 15 seconds) instead of keeping a signed-in connection.
- Not yet tried in the car.

## 17 November 2026, a second way to read the car's details

- **Fallback sign-in:** the first thing the app does after connecting is read the car's details. It signs in for that as MyBMW's own component (cdsbaseapp). If the car stops answering, it now tries again as the certificate the connection check has just used successfully, and remembers whichever works.
- **Where it stops:** the connection log now says which step the car stopped answering at (sending the certificate, MyBMW signing the challenge, logging in, or asking for the car's details).
- Not yet tried in the car.

## 17 November 2026, no AAIdrive welcome pages

- **Straight to i3D's home screen:** after a fresh install, the phone app no longer shows AAIdrive's original welcome pages, which looked like the old app. i3D's home screen has its own setup checklist.

## 15 November 2026, a clearer connection log

- **How the phone is attached:** "Connected" and "Waiting" lines now say whether the phone is on USB, Bluetooth only, or neither.
- **Every connect and drop is written:** the log used to write a repeated line only once every 10 minutes, which hid each cycle of a link that kept dropping. Connects, drops and stopped car apps are now written every time. Only the retries in between are still thinned out.

## 15 November 2026, public toilets

- **Public toilets in Navigate:** the ten nearest public toilets within 5 miles, nearest first, with free/pay, accessible, baby change and 24-hour where known. Press one to drive there. From OpenStreetMap, no key needed; customers-only and private ones are left out.

## 15 November 2026, connection tips and coming back after reversing

Ideas borrowed from the NBT-AAD Android Auto project, without its changes to the car.
- **Tap-through tip:** when the car link is ready but the car hasn't connected after 10 seconds, the connection card now suggests opening the car's list of mobile devices, choosing your phone, and tapping Phone, Bluetooth audio and Apps in turn. That makes the car open its link to the phone again.
- **A link that keeps dropping:** three connections in a row that drop within 20 seconds now show a message on the phone saying to re-pair or tap through, instead of retrying quietly.
- **Back after reversing:** when the reversing camera or parking screen takes over, the dash pauses sending pictures. If the car doesn't return to the dash by itself, i3D brings it back 2.5 seconds after you come out of reverse. It only does this when reverse came with the screen change, so leaving the dash for another menu isn't undone.
- Not yet tried in the car.

## 15 November 2026, a new Music screen with radio and podcasts

- **Two groups:** Music now opens full screen. **Choose in the car** has Radio and Podcasts. **Start on your phone when parked** has Spotify, Amazon Music, BBC Sounds and other apps, since they only let approved apps list their music. While moving, that group says to pull over.
- **Radio:** speak a station, stations near you, UK top, genres, and stations you save. From Radio Browser, a free directory, with no key.
- **Podcasts:** speak a show, the UK charts, a show's latest episodes, follow a show, and carry on listening. Episodes resume where you left off. From Apple's public podcast charts and search, then each show's own feed, with no key.
- **i3D plays these itself:** a player on the phone, sound to the car over Bluetooth like any other app. Starting one pauses other music, and choosing a phone app pauses i3D's.
- **Looks like a streaming app:** artwork tiles, a mini player at the bottom left for what was last playing, and a full now-playing screen with large artwork, a progress bar and buttons on the knob.
- Tried in the desk simulator only; not yet in the car.

## 15 November 2026, reconnecting by itself, and a connection log

- **Keeps trying while you're connected to the car:** the connection service used to give up after 20 seconds to 2 minutes without a car link. It now keeps trying for as long as the phone is plugged into the car or paired with it over Bluetooth, and stops only when it isn't.
- **Restarts after Android stops it:** if Android stopped the connection service and started it again, the service used to sit idle until the next drive. It now carries on connecting.
- **Asks MyBMW again:** if MyBMW's security service stops answering, i3D asks for it again every 5 seconds instead of waiting.
- **Brings i3D's screen back:** if i3D's car screen stops by itself while the car is still connected (a blip in the link, or the car still holding the app from a moment before), it is started again after 3 seconds, then 6, 12 and so on, up to six times. The other AAIdrive car apps get the same treatment.
- **Connection log:** each step (link found, login, i3D on the car screen, link dropped, restarts) is recorded on the phone. The home screen shows the last problem while it retries, a fourth tick for "i3D on the car screen", and **Send the connection log** / **Clear the log** tiles. Before, a failure at the last step left no trace.
- Not yet tried in the car.

## 14 November 2026, Settings as cards, Resume always bottom-left, what3words plan note

- **Settings opens as cards:** the Settings tile now goes straight to cards (Display, Car colour, Battery, Video), like Call and Music.
- **Resume stays bottom-left and on screen:** with several music apps, Resume is pinned to the bottom-left card, and the cards shrink when there are more than three rows so nothing falls off the screen.
- **what3words needs a paid plan:** the Free what3words API plan can't turn three words into a location, so a Free key is refused. The app now says this plainly instead of passing on what3words' "quota exceeded" wording, and the README says so too.

## 14 November 2026, what3words moves to the phone

- **what3words key, entered on the phone:** Send to car now has a what3words box, saved and tested the same way as the Google and Open Charge Map keys. It was previously a GitHub repository secret baked into the build, which meant it sat inside the public, downloadable APK. All three keys now stay on the phone only. Building your own copy with a repository secret still works, as a fallback, but is no longer the suggested way.

## 14 November 2026, cards, Settings as a menu, and charger availability

- **Settings is now a menu, not a single screen:** press the Settings card for a list - Display, Car colour, Battery and Video - a home for the smaller, less-used things. Turning the knob on the Settings screen no longer cycles the car colour directly; that is now one of the menu rows.
- **Call and Music menus are cards:** the top-level choices - Recents, Speak a name, All contacts, Type a name for Call; your apps for Music - show as cards, like the home screen. Anything you'd scroll through (the Recents list, All contacts, a browsed playlist) stays a plain list.
- **Music: apps first.** Pressing Music shows your installed apps as cards, so you choose what to play before anything else. **Resume** - what was last playing, with pause, skip, forward and back - is a later card, not the first one offered.
- **Chargers: live availability (optional).** With a free Open Charge Map key saved on the phone, the Chargers list shows what's reported available, in use or faulted, and the power rating, alongside the distance - not just where chargers are.

## 14 November 2026, new layout and colours

- **Home screen:** the top row is phone and media (Navigate, Call, Alerts, Music) and the bottom row is the car (Car, Journey, Chargers, Settings). The car row's icons are amber so the two rows are easy to tell apart.
- **Navigate is the map:** the separate Map card has gone. Navigate opens the full-screen map, and it stays full screen after you choose a place.
- **Day colours:** in daylight the whole screen is now light, white and silver with dark text and BMW blue, so it can be read in sunshine. At night it stays dark. It follows the sun, as the map already did.
- **Settings:** a new card. Display can be Automatic, Day or Night. The car colour and the battery details live there too.
- Tiles and list rows are squarer with a soft gradient, closer to the look of iDrive.

## 14 November 2026, after the Android Auto and CarPlay review

First batch of changes from comparing i3D with Android Auto and Apple CarPlay. None of it has been tried in the car yet.

- **While driving:** message text stays off the screen (the sender still shows, and it can be read aloud), and the All contacts list stops at 12 names.
- **Message banner:** a new message drops in at the top for a few seconds on any screen. Press the knob to hear it, answer it or clear it.
- **Replies:** answer a message with one of three set replies or by voice, for apps whose notifications allow a reply (WhatsApp, Messages and similar). A spoken reply is shown for you to confirm before it is sent.
- **Voice:** "Speak a place" in Navigate and "Speak a name" in Call, using the phone's microphone and Android's speech recognition. Spoken places show a short list to choose from.
- **Next appointment:** a calendar entry for today that has a place appears in Navigate. Choosing it looks the place up.
- **Missed calls:** a badge on the Call card, and missed callers first in the Call list.
- **Home screen:** while a route is running, the next turn and arrival time show above the cards.
- **Music:** Forward 30 seconds and Back 15 seconds, for podcasts.
- The phone's setup list has a new item, "Voice and calendar".
- **Chargers replaces Battery:** the Battery card has gone, because Car and Journey already cover it. Chargers lists the nearest charging points with distance and number of points, and a press drives to one. Battery temperature, 12 V battery and energy left moved to Car colour and info.

## 14 November 2026

- **Better address finder:** place search now forgives spelling. If the exact OpenStreetMap search finds nothing, a second, looser search runs, and far-away matches are dropped when there are nearby ones.
- **Google place search (optional):** paste your own Google Places key into Send to car on the phone and the search finds businesses by name, even misspelt, in the car and on the phone. The key is tested before it is saved and stays on the phone.
- With the car not connected, searches from the phone now look near your saved Home first.
- **Desk simulator:** `tools/simulator` builds a page that runs the car screen at a desk with a stand-in phone.

## 13 November 2026, evening

After the drive with the home screen.

- **Sections without buttons:** the row of buttons at the top of each section has gone. Each section shows its name, and a press of the knob gives its list, which always starts with "‹ Home screen". Battery and Journey have nothing to choose, so one press goes straight home. Turning the knob no longer moves between sections.
- **Fixed: no call details during a call.** The call panel relied on the phone's call notification, which needs notification access. The dash now also remembers the call it placed and reads the phone's own call state, so a call shows with the name, number and running time, and Hang up, even without that access. A new call moves the dash to the Call section.
- **Hang up:** during a call, a press of the knob offers Hang up first, in every section.
- **More than one number:** a contact with several numbers now asks which one to dial (Mobile, Work and so on). The letter wheel search shows the kind of number too.
- **Fixed:** the next-turn banner and the now-playing strip could overlap at the top of the map.
- The Calls permission now also asks for the phone state, which is how the dash knows a call is under way.

## 13 November 2026

After the first drive with the in-dash menu.

- **Fixed: no map in daylight.** The map only had a dark style, which can't be seen on the car's screen in sunshine. It now has a light daytime map and switches to dark at night by itself, from where the sun is.
- **Home screen:** i3D opens on a full screen of cards (Navigate, Call, Music, Map, Car, Battery, Journey, Alerts) with live details on each. Turn to choose, press to open.
- **Menu on the left:** the knob-press menu now takes the left half, seven rows tall, and the map stays on the right at full size. "Home screen" is the first row and every list starts with "‹ Menu", so there is always a way back.
- **Call:** a Call section and card. The list shows favourites, recent calls and all contacts, where it used to show only starred contacts (and nothing if you had none).
- **Easier font:** the dash now uses Inter throughout. Aptos belongs to Microsoft and can't be shipped in the app, and Inter is the closest free match.
- **Slicker permissions:** the phone's setup list now walks through Android's "Restricted setting" block in three numbered taps, each opening the right screen.
- **Crash on car stop:** the shutdown order is safer, and every step is guarded. If the app ever stops unexpectedly, the phone's home screen offers a "Send the report" button next time, so the real cause can be found.
- **The globe logo:** it is the car's own ConnectedDrive icon, drawn over every app. An app cannot remove it.

## 12 November 2026

- **Map stays live with the menu open:** the menu takes the top right and the map shrinks to the bottom right quarter beneath it, still showing your position, next turn, arrival time and speed limit. On the Map page the map keeps the whole screen.
- **One place for everything (new, untested in the car):** the knob press now opens a menu inside the dash, where it used to jump to the car's own menu. Navigate, Call, Music, Video and Read alerts aloud are all there, and the knob scrolls and selects. Pressing on the Music page goes straight to music, and on the Map page straight to places.
- **Straight in:** choosing i3D in the car opens the dash directly, with no menu screen first. The car entry is now named i3D.
- **Calls:** a ringing call shows only Answer and Decline. When the car switches to its own phone screen as a call connects, i3D brings the dash back once.
- **Music controls:** pause, next and previous from the menu.
- **Video from the car:** videos sent from the phone are remembered and can be started from the menu while parked.
- **Phone app:** one "Finish setting up" list with ticks replaces hunting for permissions. The original AAIdrive apps moved to the bottom as optional.
- **Fixed:** choosing a contact from the search suggestions did nothing and cancelled the route. It now rings them.
- **YouTube, parked only (new, untested in the car):** share a YouTube link to i3D or paste it into Send to car, then Play on car. It plays only while the car is stationary, stops when the car moves, and the knob stops it.
- **Docs:** the main page now covers the i3D name, finding it under ConnectedDrive, the car menu, the music picker, calls and the current list of things still to confirm in the car.
- **Music wheel (new, untested in the car):** press the knob and scroll to Music in the i3D menu. It lists your music and streaming apps, then that app's playlists and library. Press a playlist to play it. The Music page tells you where to find it.
- **Screenshots:** added [pictures of every page](docs/SCREENSHOTS.md), plus mockups of the car menu and phone screens.
- **Standalone app:** i3 Dash now has its own app ID (`me.hufman.androidautoidrive.i3dash`), so it installs next to the original AAIdrive without uninstalling it. Settings, saved places and permissions start fresh. The new app is named **i3D** on the phone, to tell it apart from the earlier build. Uninstall the earlier i3 Dash build once this one works.

- **Clearer car menu:** the entries now read "Open i3 Dash" and "Search place or contact", the unused widescreen option is gone, and a new **Places and calls** list shows your saved places and starred contacts for one-press navigating or ringing.
- Header moved down a little so the car's own logo and status bar no longer clip the tabs and the temperature.

## 11 November 2026

**Calls, alerts and tidy-ups**
- Answer and hang up from the car: press the knob during a call and choose **Answer call** or **Hang up**.
- Dial contacts from the car: choose **Search**, type a name (or "call" and a name) and pick the "Call …" row.
- New **Alerts** page showing recent phone notifications, with a count on the tab.
- New "i3D" icon for the car's menu.
- The now-playing strip no longer covers the turn instruction, and the map credit no longer covers the arrival battery figure.
- The colour page no longer blurs the car.
- Cover art for Spotify and other players is found more reliably and resent when the page loads.
- Phone app: new **Calls and contacts** button on the home screen to grant the call permissions.

**Documentation**
- README rewritten for i3 Dash, with screenshots and diagrams. The original AAIdrive README is in `docs/UPSTREAM.md`.

## 10 November 2026

- **Send to car:** share a place from Google Maps or any app, or type a place, postcode or what3words address.
- **Saved places** and recent destinations.
- **Speed limit** sign on the map with an over-limit warning.
- **Chargers** on the map and the nearest charger on the Battery page.
- **Call panel** showing who is calling.
- **Journey costs:** cost per mile, a 14 day efficiency chart and recent trips, at your own price per kWh.
- **Phone app redesign:** clear connection card and a list of large buttons, replacing the side menu.

## 9 November 2026

- Half-and-half layout with larger text and a dark night map.
- Now-playing strip and a Music page, with quicker response to the iDrive knob.
- Weather icon beside the temperature, and an **i** page for extra information.
- Tyre warning rings that only show when a tyre is low.
- Range shown in the units the car reports.
- what3words addresses in the destination search.
- Blank caption at the top of the car screen.

## 8 November 2026

- First version: full-screen i3 dashboard and open-source sat nav as a car app, with a named entry in the car's menu.
