# Backlit: visual system

**Material:** smoked slate over the aurora.
**What carries the screen:** the game's own art. Everything else is glass and light numerals.

## Colour
There is one look, slate, in dark and in light (4.0). It has no hue, so the covers and the aurora are the only colour. White marks what is chosen, and black does in the light theme.

| Token | Slate, dark | Slate, light |
|---|---|---|
| ground | #090A0C | #E6E8EC |
| lamp A, lamp B | #282D35, #1F2329 | #FAFBFC, #D3D7DD |
| accent | #F4F5F7 | #111316 |
| ink, muted | #F4F5F7, #CDD1D8 | #111316, #474C54 |
| main button | #F4F5F7 with #0E1013 | #111316 with white |
| pane | white 10% to 5% | white 74% to 46% |
| bloom | white 11% from the far end of a pane | white 80% |
| glass on a picture | #101114 at 60%, inner pane white 7% | white 62%, inner pane white 30% |

- In the light theme a pane has a faint grey lower edge, so a small button still shows on a white one.
- Glass that floats, on a picture or as the bar, has a clear rim: 6 dp on a picture, 4 dp on the bar. The words stand on a second pane inside it. Glass on the room has no rim.
- In the light theme the pane on a picture turns white too.

`ContrastTest` holds 4.5 to 1 for text on the ground, on panes and over 4,000 random pictures, in both themes.

## Acrylic
- A card on the room is one flat step of smoke with no outline and no bloom, corner 24. Only what floats, and what can be pressed, has an edge. In the dark the smoke takes 48 percent of the ground, so words hold over the aurora.
- **Glass on a picture** is frosted. On Android 13 and newer it also bends the picture at its rim. Text sits only inside it.
- **The dock and its add button** are liquid glass on Android 13 and newer: the page behind is 6 dp out of focus and tinted, 46 percent smoke on dark and 58 percent white on light. Over the outer 28 dp it shows what lies up to 24 dp further in, and red and blue part from green by 15 percent of that. On Android 12 the bar only blurs. Older phones get a nearly solid one. The library bar, the panel for choosing games and the side rail are the same glass since 3.0.
- On a picture, controls are smoked with white icons in both themes.

## Art
Two lists for each game, best first (`Covers.art`). Every list ends in a made picture, so nothing is ever blank.
- **Cover:** the chosen photo or cover, Steam's box, then a made cover.
- **Scene**, for large areas: the chosen photo, Steam's wide art, RAWG's picture, a wide screenshot, the cover, then a made scene. App Store screenshots carry slogans, so they are only used out of focus.
- **Made cover:** the icon as a tile at its own shape, corner 22.5%, lit top edge, soft shadow, over a field far out of focus. The field is never brighter than 0.16, so the icon stands out. Older icons with their own outline stand on a dark tile. Rows use a larger icon.
- **No picture at all:** the first letter in Anton on two colours worked out from the title, always the same for that title.
- A picture that does not carry its title gets it written on in the library.

## Type
Hanken Grotesk 300, 400 and 600, and Anton for game titles in capitals. Both are bundled.

| Role | Size | Face |
|---|---|---|
| Game page title | 64, down to 30 | Anton |
| Review title | 44, down to 26 | Anton |
| Playing title | 36, down to 24 | Anton |
| Card and cover title | 20 and 16 | Anton |
| Year total | 88 | Hanken 300 |
| Review score | 80 | Hanken 300 |
| Ratings and stats | 44 | Hanken 300 |
| Hours on the playing pane | 36 | Hanken 300 |
| Screen title | 28 | Hanken 400 |
| Section | 16 | Hanken 600 |
| Body, writing | 15, 18 | Hanken 400 |
| Secondary, meta | 14, 13 | Hanken 400 |

A title takes the largest size that fits without cutting a word. Capitals are for game titles only, and a screen reader hears the title as written. Everything else is sentence case. Figures are tabular.

## Shape and space
- 4 dp grid. Gutter 20 dp on every page. Titles, text and the edges of cards share it.
- Corners: playing card 36, calendar and chart 32, pane inside the card 28, buttons 26, panes 24, covers 18, screenshots 12, rating blocks 8.
- Buttons are 52 dp high, chips 44 dp and tags 36 dp in a 48 dp target, the bar 60 dp.
- The open tab shows its name on white, or on black in the light theme. The others show only an icon and say their name to a screen reader. The add button is a circle of its own beside the bar.

## Diary list
Three steps of size tell a month, a day and an entry apart: month 32 dp above, day 12 dp above, entries 8 dp apart. The month in view stands fixed over the list, which fades out under it over 12 dp. A day shows its hours only when it has more than one entry.

## Notice
One pane on Playing, at most one at a time: what happened as a title, one or two sentences, then one or two pills. No icon, no colour, no badge.

## Signature: the rating blocks
Ten blocks that fill with the game's accent in tenths, with the score above them as a light numeral between minus and plus. Tap or drag. Clear removes it. Always 48 dp high, one drag target. A tick is felt at every half. TalkBack reads "8.5 out of 10" and adjusts it by halves, and the buttons by tenths. The yearly goal is a ring.

## Chart
One line for the year, by hours or by games finished. A ring knob stands on the fullest month until another is dragged to or tapped, with a dashed drop to its letter, and the numeral above reads it out. The line stops at the current month. No axis.

## Your taste
One main chart: each genre as a point on a line from the user's average, with the score beside it. Only the best genre is lit. Lengths and platforms are plain rows of numbers. The scale starts near the lowest score, which a point allows and a bar would not.

## Calendar
A played day is a square lit by the accent at .22, .42, .66 or .95, with the game's picture as a 32 dp disc on it. The rim that shows is what reads as light, so the number stays on the picture's own shade. One hue, four steps, with a legend. On a phone it opens in a sheet from the month above the list, and on a wide window it stands beside it.

## Aurora
The one thing that moves behind every page, picture and bar. Nothing paints a solid band over it: what scrolls under a bar fades out by itself. Three curtains of light hang one behind the other. The hem of each is a slow wave and its brightest line, the light above it thins out upward, and soft folds wander along it. It gives way toward the left, where the headings stand.
- **Colours:** blue at the hem and violet above it. On a game's own page they come from its cover. They cross over in the finger's own time while a page is swiped.
- **Limits:** the light is capped so that text holds 4.5 to 1 over every shade it makes. `AuroraTest` measures real pixels for more than 60 lights in both themes.
- **Cost:** worked out on a picture 72 cells wide and drawn large, 30 frames a second at most. It stands still when Android's animations are off.

## Shelf buttons
Four circles of 56 dp in a row with their names under them. The shelf the game is on is filled in the main button's colours. Other takes the name of what it holds, such as Wishlist.

## Progress ring
A ring in the accent that starts at the top. 28 dp on the game page, and large over the darkened cover in its sheet, where it is dragged round to the percent or set by one of five buttons. It does not jump from full to empty at the top.

## Time to beat
One bar as long as the longest time known. The accent is the user's own hours, and ticks in the text colour mark the others with their hours above. When the user has played longer than everyone, the bar ends at their hours.

## Scores of others
Rings of 64 dp in the accent, each with its number, whose it is and out of how much. Never more than four.

## The tour
Marked covers get a rim and a tick in the accent, and drop on to a lit shelf at the foot of the page.

## Wide windows
From 600 dp the bar becomes a rail at the left, 72 dp wide, with the names always shown. From 840 dp the picture and the main action stand on the left half and the rest scrolls on the right. Single lists and sheets are at most 600 dp wide and centred.

## The timer
The time in the numeral face at 52, in the text colour while it runs and muted while it is paused. It counts by the second and nothing else on the card moves.

## Recap cards
One fact to a card, over the picture of the game it is about. The picture gives way to the ground before the words begin, sooner on cards with a list. Short bars under the card say how far along it is.

## The tab bar's highlight
One pill. Its front edge leaves first and its back edge follows, over 70 percent of the way each, and it is 3 dp thinner at the middle. It moves with the pages and has no timing of its own. Icons and names under it are drawn in the ink that reads on it, so one that is half covered is half in each.

## Choosing games
Every cover gets a circle: empty until chosen, then filled with a tick, with a 3 dp ring around the cover. The main colour fills it. The panel with Move, Lists, Edit and Delete is the same glass as the tab bar and stands in its place.

## The library bar
Since 3.1 it slides 56 dp down and fades once a scroll has gone 60 px down, and comes back after 60 px up or at the top.

The same liquid glass as the tab bar, 8 dp above it, 56 dp high, and as wide as the page allows up to 480 dp. Search, then shelves and lists that scroll, then the filter button with an 8 dp accent dot while a filter is on. It fades with the library as the pages move. While searching it is only a text field, and the tab bar makes room for the keyboard.

## Rows that fold
Settings are the account, the theme and two columns of tiles, three on a tablet. A tile has its icon at 24 dp, its name and how it stands. Each opens a short page. A tile left over lies across the foot. Inside a page and in the search, rows are 56 dp high and fold with an arrow that turns by half.

## How it was
One bar for each evening, 4 dp wide and 4 dp apart: 20 dp high and lit for great, 12 dp for fine, 4 dp for a slog. The count stands beside it in words.

## A shared game
Only a sheet, over the app it came from. Cover, title, then the wishlist as the one filled button.

## Weekday chart
Seven bars, the busiest in the accent and the others in the track colour, each with its hours above its name. At large text the names are single letters.

## Under the bar
Lists fade into the ground before they reach the floating bar, so it never cuts a line of text in half.

## Motion
The living background stops while a page scrolls and 60 seconds after the last touch. It slows down over 1.5 seconds and picks up over 0.8.

What moves in space runs on a spring, so it can be caught halfway and keeps its speed: slide and travel for pages and pictures, fold for what opens, touch under a finger, settle and rise for what lands. What folds never passes its size, and the others pass their mark by little. What fades keeps a curve: entrances cubic-bezier(0.22, 1, 0.36, 1), interactions cubic-bezier(0.2, 0, 0, 1).

| What | Behaviour |
|---|---|
| Opening the app | the playing card rises 12 dp over 400 ms, the smaller cards after it. Once per launch |
| Cover to game page | the picture grows into place on the travel spring |
| Changing tabs | pages follow the finger, or slide on a spring after a tap. The one leaving fades, and the light changes with them |
| Opening any other page | slides in from the side by a fifth of the width, and back out the same way |
| Changing months | slides towards the month chosen, 300 ms |
| Opening a game | the description, rating and review rise 12 dp, 60 ms apart. Once per visit |
| Filtering or sorting the library | covers glide to their new places on the slide spring |
| Read more | the text opens out on the fold spring |
| Pushing a row aside | it follows the finger up to 104 dp, ticks once at 72 dp, and springs back |
| Opening a settings row | it folds on a spring that never passes its size, and the arrow turns with it |
| Marking a game in the tour | its cover drops 12 dp on to the shelf |
| Opening the year | the bars grow, 500 ms |
| Pressing | scales to 0.97 at once, and gives a little when let go |
| Another game takes over | the light crossfades, 500 ms |
| Tilting the phone | the right light shifts up to 36 dp, the left 72 dp, pictures behind glass 8 dp. It settles back within seconds, so any grip is the middle |
| Scrolling a game page | the picture lags by a fifth. The fade under the words stays put, so contrast holds |
| Finishing a game | its cover comes forward, the score counts up under it, and it drops on to the shelf beside the last one finished. About 3 s. A tap or Back ends it |
| A score changing | each figure turns like a wheel to its new place, the way the score went |
| Waiting | nothing for the first moment, then faint shapes of what is coming, still, which give way to it |
| Liking | the outline gives way to a rose disc that opens into a lavender ring, the heart springs back in rose, and seven pairs of sparks drift out and fade, 950 ms. Taking it back only shrinks from 0.8 |
| A count changing | the number rolls up or down by half its height, 220 ms |
| Sending a comment | it unfolds at the end of the list and the page scrolls to it, 300 ms |
| Animations off in Android | everything appears in its final state |

## Series blocks
The rating blocks again, one for each game in order of release: lit when finished, half lit when on the go, unlit otherwise. 24 dp high on the series page, 16 dp on a game page, 12 dp in a list. Games that are not in the library show their cover at half strength.

## Nearby scores
Under the rating blocks, one line of meta text and two cells side by side, lower on the left and higher on the right as on the scale. Covers are 36 by 48 dp. The line and both cells keep their height, so nothing below moves while a finger does.

## Rate and review
The game's art at the top, running out into the page over the title. No pane. Below it the score at 80 with minus and plus on glass, the ten blocks, the games just below and above, then the words. Who sees it and Save share one row at the foot, 56 dp high. Back also keeps what was written.

## Following
On Home the game's box fills the left side of a post from top to bottom, 38 percent of its width and at most 160 dp. A post is never lower than the whole box. Beside it: the face at 32 with "Mira rated" and the time, then the title with the first studio under it and the score at 40, then the words, then heart and comment with their numbers only. A list has four boxes there. The plus that adds the game, or saves the list, stands on the box. The card has the game's own colors.

Everywhere else: A post reads like a sentence and is one card, the same on a person's page and on the profile. At the top a face of 40 dp, "Mira finished and rated it 9.2" with the name in 600, and the day and time in meta. Then the cover at 96 dp, the title, "by" and the studio, ten small blocks for a score, and the reader's own shelf as a pill. Then the words, then Like and Comment by name, which turn into "3 likes" and "2 comments". A post of your own has a cross in its corner. There is never a card inside the card. A given heart is rose, `#FF8296` on dark and `#B4233F` on light, the one colour no cover changes. 32 dp between shares. Faces without a picture are a letter on one of seven quiet tones.

The two bars of a comparison are ink for you and grey for them, always with the number.

## Playing now
At the top of the Library. The games being played are cards of 28 dp corners and at least 224 dp, one across the page or a strip where the next one shows. Two round buttons on the picture, never more. Sections are 32 dp apart.

## Ratings of everyone
Your score and the average stand side by side as numerals of the same size, with a hairline between. Under them ten bars, 1 to 10, in grey, and yours in ink. Games rated in one go are one post: up to four covers down its side, and beside them each title with its score. Past five, the first four stand and the rest open in place.

## Home
No tab has a title: the dock names it, and so does TalkBack. The bell, Find people and Settings stand in one line with the first thing on the page, or in a line above it where the width is short. News is an 8 dp rose dot in a 2 dp ring of the ground color at the upper right of the bell, and in words for TalkBack. In the list a new line has the same dot at its end.

The feed starts under its two choices. No game of your own stands above it. In Everyone, someone you do not follow takes at most three cards out of any 24 hours, scores given in one go count as one, and the same longer text stands once. Their profile shows all of it, and Following has no limit.

Everyone goes by day, newest day first. Within a day a post moves up by 5 hours when it is by someone you follow or someone they follow, by 4 when it is about a game in your library or on your wishlist, and by 2 when it says something. The same person or game never comes twice in a row while the day has another post to put between. The next page always goes below what was there, and nothing moves until the feed is read again. Following is newest first.

A vote is a row for each game, 48 dp high in a post and with its cover on the post's page. How many votes each has fills the row and stands at its end, but only once you have voted, so nobody is led by it.

## Profile banner
264 dp of the favorite game's art from the top edge, fading out before the name. 72 dp of it stay free above the name. Four covers in a row below. No banner without a favorite or a score.

## Comments
Replies stand 36 dp in from the comment they belong to. The heart of a comment is 18 dp, that of a post 22 dp.

## Profile pictures
A light glyph on one of eight quiet grounds: rust, plum, teal, navy, moss, wine, ochre and slate. A second layer is the same light at 55 percent, and details are cut out to the ground. No outlines, no gradients. The name of a picture never changes, because it is what others' phones read.

## On the web
The web app takes its colours, letters, corners and words from here. Its bar is the same glass without the lens. From 820 px on it stands at the left as a rail with names, the feed is 600 px wide, and a post has its box at the left, as in the app. A post, a game and a person's page begin with a banner that fades into the aurora. The start page and the sign-in page have the leaning wall of covers. The library is 760 px wide, with the game being played on the stage above the covers. Your score is the ten blocks, and they are the slider. What is your own on a game's page stands above what others say. Over a picture the name and the button at the top stand on the glass of the bar. The aurora is drawn at 84 or 144 points across and stretched. It rests with reduced motion, in a hidden tab, and after two minutes without a touch.

## The mark
A B with a four-pointed star cut out of its waist and a ring around it, always in one colour. The app icon has it in white on slate, with the aurora blue at the top right and violet at the bottom left. Themed icons, notifications and the head of the web page use the shape alone.

## Icons
Outlined, 1.75 stroke, rounded ends, in the text colour. Never emoji, never decorative.
