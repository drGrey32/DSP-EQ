# Tests with people: scripts

Scripts for the three tests that `DESIGN.md` §11.5 lists as open. Use the interactive design (the "Soundstage DSP —
app design" artifact) on a tablet or a laptop at about the head-unit size, or on the head unit when an APK exists.
Write the results in `DESIGN.md` §11.5, with the date and the number of people.

People: 5 for each test (HighBar PROC-12, PROC-13, PROC-15). At least 3 who drive and listen to music in the car, and
not the owner. Use different people for the one-second test and the five-second test, because the first test shows
the screen.

## 1. One-second test (PROC-13): personality

Goal: the screen gives the feeling that the design plan asks for (calm, precise, made for the car).

1. Say: "I will show you a screen for one second. Then tell me three words that describe it."
2. Show the Tune screen in Night for 1 second. Hide it.
3. Write down the three words, exactly.
4. Do steps 2 and 3 again with the Tune screen in Day (same person).

Pass: the most frequent words match the plan (for example calm, precise, premium, car, pro). A word such as "busy",
"cheap", "generic" or "toy" from 2 or more people is a finding.

## 2. Five-second test (PROC-15): first action

Goal: people find the first action without help.

| Screen | Question after 5 seconds | Correct answer |
|---|---|---|
| Tune | "You want less bass at 140 Hz. What do you touch first?" | Band 1 on the graph, or the 140 Hz chip |
| Processing, Volume chain | "The sound distorts at full volume. What do you touch first?" | "Run the volume check" |
| Start view, "The head-unit software changed" | "You want your own sound back. What do you touch?" | "Apply “Recommended v3, WRX HK”" |
| Start view, "The head-unit service is missing" | "What happened, and is anything broken?" | The app cannot reach the chip; nothing was changed |

1. Show the screen for 5 seconds. Hide it.
2. Ask the question. Write down the answer, exactly.

Pass: 4 of 5 people give the correct answer for each screen. Judge the group, not each person.

## 3. Task test (PROC-12): J2, J4, J7

Goal: people finish the essential journeys, and we see where they stop.

Before: open the design on Tune, Night, preset "Recommended v3, WRX HK". Start a timer for each task. Do not help;
when a person asks, say "What would you try?" Write down each stop, each wrong touch and each question.

| Task | Say | Success | Time limit |
|---|---|---|---|
| J2 | "Make the band at 900 Hz 2 dB lower, then save." | Band 2 at −4.5 dB, Save shows "Saved" | 60 s |
| J4 | "Measure the car with the USB microphone and save the result as a new preset." | Review step reached, preset saved with a name | 3 min |
| J7 | "The sound distorts at full volume. Fix it without making normal listening quieter." | Volume check run, "Apply these values" touched | 90 s |

After each task, ask: "On a scale of 1 to 7, how easy was this?" (Single Ease Question).

Record for each task: success (yes, with help, no), time, the SEQ score, and each problem with a screenshot and a rule
ID (PROC-16). Pass: 4 of 5 people succeed without help, and the median SEQ is 5 or more.

## Result table (fill in)

| Test | Date | People | Result | Pass |
|---|---|---|---|---|
| One-second, Night | | | | |
| One-second, Day | | | | |
| Five-second, 4 screens | | | | |
| Task J2 | | | | |
| Task J4 | | | | |
| Task J7 | | | | |
