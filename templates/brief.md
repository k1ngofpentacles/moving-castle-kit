# Brief: <module> <step> part <A>

<!-- Write the task, the keys and the acceptance check. Do not copy content the store holds: name its key.
     Then run `python tools/ctx/ctx.py pack <this file>` and give the builder the .packet.md path.
     One part of a step per brief; a second part is a second brief for a fresh builder. -->

## Task
What to build, in the order to build it. Decisions already taken are named by key, not restated.

## Context (expanded into the packet)
- design:<name>#<section>
- dec:<name>
- api:<section>
- src:<alias>:<Class>.<member>
- play:<name>

## May touch
The paths this builder may edit. Nothing else.

## Done when
The test set and counts that must pass, the new tests expected, and any check a script can run.

## Notes file
docs/notes/<step>-<part>.md
