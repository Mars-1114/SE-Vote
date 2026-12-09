# Reviewer Grading Formula

> version **1.0**, created by **嚴偉哲(@Mars-1114)**

> **V1.0 Note:** \
> This formula replaces the previous z-score filter. Do not apply the old formula.

## Description
This algorithm detects the outliers of the voting results using:
1. Peer support score
2. Voting distribution
3. Class agreement

It measures the peer agreement of one's votes.

## Assumption
- For a reviewer, best and worst presenter is different.
- The number of lazy students is negligible (less than 5).
- The number of participating reviewers is more than 50.
- The number of participating presenters is between 2 and 4.

## Notation
- $A$, $C$ - Vote of best and worst performance.
- $B$ - Does not receive a vote. ($U - (A \cup C)$)
- $x$ - Quantified representation of $A$, $B$, and $C$.
    - $A:x = 1$
    - $B:x = 0$
    - $C:x = -1$
- $N$ - Number of participating reviewers.
- $f^{(k)}$ - Leave-one-out (the examined reviewer) operation on the voting distribution, where $f$ is any function / procedure.

## Procedure
### 1. Data Collection
Once the TA concludes the class, the system collect votes from `FormSubmission` and count the votes of one presenter $i$ to get $N_{iA}$, $N_{iB}$, $N_{iC}$.

To examine the reviewer $k$, remove their vote from the tally to form $N^{(k)}_{ix}$.

Use these to obtain the voting distribution:

$$
P^{(k)}_{ix} = \frac{N^{(k)}_{ix}}{N - 1}
$$

### 2. Class Agreement
Compute the Shannon entropy of the distribution:

$$
H^{(k)}_i = -(P^{(k)}_{iA}\log{P^{(k)}_{iA}} + P^{(k)}_{iB}\log{P^{(k)}_{iB}} + P^{(k)}_{iC}\log{P^{(k)}_{iC}})
$$

Normalize $H^{(k)}_i$:

$$
\bar{H}^{(k)}_i = \frac{H^{(k)}_i}{\log{3}}
$$

Next, compute the base support score of **$x$-voter to A-voter**:

$$
w^{(k)}_{iA}(x) = \max(0, 1 + (1 - (\bar{H}^{(k)}_i)^2)(x - 1)(1 - t))
$$

And the base support score of **$x$-voter to C-voter**:

$$
w^{(k)}_{iC}(x) = \max(0, 1 - (1 - (\bar{H}^{(k)}_i)^2)(x + 1)(1 - t))
$$

Here, $t$ represents the base support of $B$-voters to the 2 extremes ($A$ and $C$).

> **Explanation:** \
> The objective is to satisfy the following rules:
> 1. Reviewers with the same opinion always give ***full support***.
> 2. Support for opposite opinions decreases as entropy decreases — that is, as peer agreement increases.
>   - **Example 1:**  Voting distribution is $P^{(k)}_{iA} = 1$, $P^{(k)}_{iB} = 0$, $P^{(k)}_{iC} = 0$. For an examined reviewer who votes $A$, students that vote $A$ gives ***100% support***; those who vote $C$ gives ***0% support***; the rest ($B$-voters) gives somewhere inbetween.
>   - **Example 2:** Voting distribution is $P^{(k)}_{iA} = \frac{1}{3}$, $P^{(k)}_{iB} = \frac{1}{3}$, $P^{(k)}_{iC} = \frac{1}{3}$. For an examined reviewer who votes $A$, students that vote $A$, $B$, or $C$ should all give ***100% support***.

> **Note:**
> - We use $t = 0.25$ in this version of implementation. This parameter can be adjusted according to needs.
> - By entropy convention, $0\log0 := 0$.

### 3. B-voter Adjustment
Define support decay rate $\beta$ for adjustment:

$$
\beta^{(k)}_{iA} = \frac{P^{(k)}_{iC}}{P^{(k)}_{iA} + P^{(k)}_{iC}}
$$
$$
\beta^{(k)}_{iC} = \frac{P^{(k)}_{iA}}{P^{(k)}_{iA} + P^{(k)}_{iC}}
$$

And compute the weights of $w(x)$:

$$
v^{(k)}_{iA}(x) = \max(0, 1 + \beta^{(k)}_{iA}(1 - \bar{H}^{(k)}_i)(x - 1))
$$
$$
v^{(k)}_{iC}(x) = \max(0, 1 - \beta^{(k)}_{iC}(1 - \bar{H}^{(k)}_i)(x + 1))
$$

> **Explanation:** \
> If $P^{(k)}_{iA}$ is way higher than $P^{(k)}_{iC}$, we can naturally assume the opinion of $B$-voters leans towards $A$-voters rather than $C$-voters.

> **Note:** \
> If both $P^{(k)}_{iA}$ and $P^{(k)}_{iC}$ are $0$, set $\beta^{(k)}_{iA} = \beta^{(k)}_{iC} = 0.5$.

### 4. Support Score
Compute the peer support score:

$$
W^{(k)}_{iA}(x) = w^{(k)}_{iA}(x) \times v^{(k)}_{iA}(x)
$$
$$
W^{(k)}_{iC}(x) = w^{(k)}_{iC}(x) \times v^{(k)}_{iC}(x)
$$

Then, we can have the class support score:

$$
S^{(k)}_{iA} = P^{(k)}_{iA} \times W^{(k)}_{iA}(1) + P^{(k)}_{iB} \times W^{(k)}_{iA}(0) + P^{(k)}_{iC} \times W^{(k)}_{iA}(-1)
$$
$$
S^{(k)}_{iC} = P^{(k)}_{iA} \times W^{(k)}_{iC}(1) + P^{(k)}_{iB} \times W^{(k)}_{iC}(0) + P^{(k)}_{iC} \times W^{(k)}_{iC}(-1)
$$

Suppose reviewer $k$ votes $A$ for presenter $i$ and $C$ for presenter $j$, the final support score, $L$, is:

$$
L_{ij} = \frac{S^{(k)}_{iA} + S^{(k)}_{jC}}{2}
$$

### 5. Outlier Threshold
The threshold for flagging an outlying reviewer is:

$$
\boxed {L_{ij} \le 0.3815}
$$

If a reviewer's $L_{ij}$ is above $0.3815$, they receive $100$ for that week; otherwise, they receive $60$.

> **Notice:** \
> Implementation uses unrounded $L_{ij}$ to compare. \
> This procedure is one-pass, meaning it doesn't recompute the support score after flagging the outliers.

> **Note:** \
> This threshold is chosen from the experiment using synthetic dataset ($n = 6800$) combining set distributions with labelled lazy reviewers who vote randomly.
> We pick the threshold with the maximum $F_{0.5}$ score.
> The experiment is conducted by *GPT-6 Luna (XHigh)*.