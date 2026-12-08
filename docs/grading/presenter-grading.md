# Presenter Grading Formula

> version **1.0**, created by **嚴偉哲(@Mars-1114)**

## Description
This algorithm takes the vote result of the reviewers to calculate the grade of the presenter. Only the unflagged reviewers is used.

## Assumption
- The number of participating reviewers is more than 50.
- The grading procedure for reviewers finishes before this.
- The configuration file `/apps/SE-form-backend/application.yaml` is set up readily.

## Notation
- $A$, $C$ - Vote of best and worst performance.
- $B$ - Does not receive a vote. ($U - (A \cup C)$)
- $X$ - The vote rating set $\{A, B, C\}$
- $N$ - Number of contributing reviewers. Meaning the reviewer is not excluded from presenter grading.

## Procedure
### 1. Data Collection
Once the system finishes grading the reviewers, take all the votes of reviewers from `FormSubmission` with `ReviewerGrade.grade = 100`.

For a presenter $i$, count the vote to get $N_{iA}$, $N_{iB}$, and $N_{iC}$. Use these to compute the voting distribution:

$$
P_{iX} = \frac{N_{iX}}{N}
$$

### 2. Presenter Grading
Define the score mapping $f(x)$ to be:

$$
f(x) = \begin{cases} 
  100 & \text{if } x = A \\
  85 & \text{if } x = B \\
  70 & \text{if } x = C 
\end{cases}
$$

Use this to directly compute the weighted score:

$$
S_i = P_{iA} \times f(A) + P_{iB} \times f(B) + P_{iC} \times f(C)
$$

> **Note:** \
> The mapping $f(x)$ can be configured in `/apps/SE-form-backend/application.yaml` according to needs.

### 3. Adjustment
Given the group of presenters of that week $P = \{i_1, i_2, ..., i_m\}$. If:

$$
S_i < 90, \forall i \in P
$$

, then shift the score of all presenters so that the presenter with the highest score receives $90$.

> **Note:** \
> The threshold $90$ can also be configured in `/apps/SE-form-backend/application.yaml`.