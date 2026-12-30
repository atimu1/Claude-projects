#!/bin/sh
# Tests the tapping logic on a computer, no phone needed.
cd "$(dirname "$0")/.." && out=$(mktemp -d) && s=app/src/main/java/com/tuesdaysaver/app
javac -d "$out" $s/Item.java $s/Perk.java $s/Choice.java $s/Rules.java $s/Brain.java test/BrainTest.java && java -cp "$out" com.tuesdaysaver.app.BrainTest
