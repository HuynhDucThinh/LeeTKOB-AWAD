# Next Greater Element to the Right

Given an array of $n$ integers $a_0, a_1, \dots, a_{n-1}$, for each position $i$ ($0 \le i < n$) find the **next greater element to the right**: the value $a_j$ at the smallest index $j > i$ satisfying $a_j > a_i$, or `-1` if no such element exists.

## Input

- Line 1: an integer $n$ ($1 \le n \le 10^5$).
- Line 2: $n$ space-separated integers $a_0, a_1, \dots, a_{n-1}$ ($-10^9 \le a_i \le 10^9$).

## Output

Print a single line containing $n$ space-separated integers, where the $i$-th value is the next greater element to the right of $a_i$ (or `-1` if none exists).

## Example

Input:
```
6
2 1 5 6 2 3
```

Output:
```
5 5 6 -1 3 -1
```

## Limits

Time limit: 2 seconds. Memory limit: 256 MB. Compiled with `g++ -std=c++17 -O2`.
