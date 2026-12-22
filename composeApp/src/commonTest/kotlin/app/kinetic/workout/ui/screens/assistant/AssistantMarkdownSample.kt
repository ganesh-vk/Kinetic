package app.kinetic.workout.ui.screens.assistant

/** Exercises every supported feature. Paste it into the app to check rendering by eye. */
internal val ASSISTANT_MARKDOWN_SAMPLE = """
# Your push day
Here is a **6 week** plan with *slow* negatives, ~~no~~ `RPE 8` caps and a [guide](https://example.com/guide).
Budget: ${'$'}20 to ${'$'}30, about ~8 reps, 5 * 3, 3*8*80 kg, snake_case & R&D.

## Main lifts

| Exercise | Sets | Reps | Weight | Notes |
|:--|--:|:-:|---|---|
| **Bench press** | 3 | 8–10 | 80 kg | Pause<br>each rep |
| Overhead press | 3 | 6-8 | 47.5 kg | `RPE 8` or [lighter](https://example.com) |
| Dips | 2 | 12 | BW | Stop before failure |

| Lift | 1RM |
|---|---|
| Squat | 140 |
| Row | 95.5 |

### How to progress
**Rest:**90 seconds between sets.

1. Warm up
   - Band pull-aparts
     - 2 × 15
       - Slow
2. Add load:

   ```kotlin
   val next = if (reps >= 10) weight + 2.5 else weight // a deliberately long line that has to scroll
   ```

3. Cool down

9. Nine
10. Ten, with a line long enough to wrap so the hanging indent can be checked on a narrow phone

- [x] Bench
- [ ] Row

> **Tip:** keep your shoulder blades *down*.
>
> > Nested note

---

Estimate: \( 1RM = w \times (1 + r/30) \)

${'$'}${'$'}
\frac{w \times r}{30} + w \approx 1RM_{est}^2
${'$'}${'$'}

~~~text
Mon  Push
Tue  Pull
~~~

<details><summary>More</summary>

Hidden **detail** with 5&nbsp;kg &amp; H<sub>2</sub>O.

</details>

Aim for <weight> x <reps>. ![Bench setup](https://example.com/bench.png)
שלום **עולם** 💪🏽 مرحبا
https://example.com/a/very/long/path/that/keeps/going/without/any/break/at/all/until/it/must/wrap?x=1&y=2

See the [review][acsm] for details.

[acsm]: https://example.com/acsm
[2]: https://example.com/unused
""".trim()
