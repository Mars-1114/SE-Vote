# Presenter Grading Formula

> version **1.0**, created by **嚴偉哲(@Mars-1114)**

## Description
This algorithm takes the vote result of the reviewers to calculate the grade of the presenter. Only the unflagged reviewers is used.

## Assumption
- The number of participating reviewers is more than 50.

## Notation
- $A$, $C$ - Vote of best and worst performance.
- $B$ - Does not receive a vote. ($U - (A \cup C)$)
- $N$ - Number of participating reviewers.

## Procedure
### 1. Data Collection
