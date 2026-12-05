# RunTime AI validation

This package evaluates the three production AI features without making route requests or recording real runs:

1. **Pace plan**: compares model-produced pace sections with 100 pre-labeled Korean requests.
2. **Route briefing**: evaluates generated briefings from 40 fixed route-feature inputs.
3. **Live coaching**: evaluates coaching cues from 40 synthetic run timelines, plans, pace histories, priorities, and hills.

The briefing and coaching fixtures are synthetic. Coaching GPS coordinates are made-up test coordinates and are not sent to Gemini; the prompt uses only derived split pace, plan, goal priority, and hill summaries.

The package is additive under `api/evaluation/ai_validation/`; it does not change the app's production prompts, APIs, or route-generation behavior. It reuses the production prompt builders and response post-processing so the tested behavior matches the current backend implementation.

## Run model calls

Run these commands from the backend directory. The existing `backend/.env` must contain `GOOGLE_API_KEY`. Results go to `backend/ai_validation_results/`, which is ignored by Git. A case result is appended immediately so a stopped run can be continued with `--resume`.

Start with a small batch:

```powershell
python -m api.evaluation.ai_validation.runner --feature pace --call --limit 10
python -m api.evaluation.ai_validation.runner --feature briefing --call --limit 5
python -m api.evaluation.ai_validation.runner --feature coaching --call --limit 5
```

The default delay is 10 seconds between calls. The test runner allows up to 30 seconds for one response so slower outputs can still be reviewed; this is separate from the 10-second spacing. It reports median/p95 latency and the share of completed calls under 10 and 15 seconds. For a strict check against the app's 10-second pace-plan/live-coach timeout, pass `--timeout-seconds 10`; record the chosen timeout because it affects the failure rate. A failed/timeout call is recorded and the next scenario continues.

The 100 pace cases are 20 semantic families with five clear phrasing variants each. Run a whole family first:

```powershell
python -m api.evaluation.ai_validation.runner --feature pace --family-id PP-01 --call --limit 5
```

Run all 100 pace cases only after the small batch looks healthy. Calls above 25 require an explicit confirmation flag:

```powershell
python -m api.evaluation.ai_validation.runner --feature pace --call --limit 100 --confirm-large --resume
```

To run every briefing or coaching scenario, set `--limit 40`. To run all three features in one batch, `--feature all` applies the limit separately to each feature. Large batches require `--confirm-large`.

## Automatic pace-plan measures

Each case checks the final plan returned by the production post-processing function, while also preserving the raw model response. A case passes only if the model response is valid, selected distance and pace range are preserved, the expected number of sections is present, every boundary is within 100 m, and each section's target pace center is within 15 seconds/km of its gold value.

The command writes `pace_metrics.json` and `pace_results.csv`. The result workbook is a review template with all gold cases and rubric rows already populated. Import the matching result CSV after a call, or rebuild the workbook from saved JSONL using `build_workbook.mjs` in an environment with `@oai/artifact-tool`. It reports:

- Exact selected-distance and selected-pace-range rates.
- Exact section-count rate.
- Section-boundary accuracy within 100 m.
- Pace-center accuracy within 15 seconds/km.
- Full-case pass rate and macro-average pass rate across the 20 semantic families.
- Invalid-JSON rate, median/p95 latency, and the share of completed responses under 10 and 15 seconds. Timeouts/errors are reported separately from completed-call latency.

Targets to register before the first full run: selected distance and selected pace range 100%; section-count rate at least 85%; boundary accuracy at least 85%; pace-center accuracy at least 90%; macro family full-pass rate at least 80%. These are project acceptance thresholds, not industry benchmarks. Review error examples by family before changing prompts, then rerun the same cases and compare the same metrics.

## Briefing and live-coaching outputs

Generate outputs first, then ask the LLM judge to rate them:

```powershell
python -m api.evaluation.ai_validation.runner --feature briefing --call --limit 40 --confirm-large --resume
python -m api.evaluation.ai_validation.runner --feature coaching --call --limit 40 --confirm-large --resume
python -m api.evaluation.ai_validation.runner --feature all --judge --limit 40 --confirm-large
```

Set `GEMINI_JUDGE_MODEL` in the environment to a different available Gemini model if you want a separate judge. If it is unset, the production model is reused. Same-model judging is useful as a consistency check but is not independent evidence and can inflate agreement.

Outputs are saved in `briefing_results.jsonl` / `coaching_results.jsonl`, with matching CSV files. The judge writes `briefing_judge.jsonl` and `coaching_judge.jsonl`. The run summaries include success/error counts, fallback count, and latency. No API keys are written to results.

The judge also writes `briefing_judge_results.csv` and `coaching_judge_results.csv`. These CSVs contain one row per scenario, rubric dimension scores, critical-failure flag, latency, and error status. To fill the workbook manually, copy generated text into the matching row in `Briefing Cases` or `Coaching Cases`, and join judge score rows into `Human Ratings` by `feature + case_id + dimension`. Do not enter AI judge scores in the human-rating columns.

## Human rating procedure

Use the provided `RunTime_AI_Validation.xlsx` workbook. Review the generated text before seeing the AI-judge scores. Two reviewers should score independently and should not discuss ratings until both are entered. A third person can resolve disagreements, but do not silently replace the original two ratings; preserve them for the agreement analysis.

Use the same five-point scale for each dimension:

| Score | Anchor |
| --- | --- |
| 1 | Fails or creates risk: contradicts key facts or gives unsafe advice. |
| 2 | Poor: misses or misunderstands an important input. |
| 3 | Mixed: mostly relevant, but misses important context or gives little usable guidance. |
| 4 | Good: correct and useful with only a small omission. |
| 5 | Excellent: grounded in all key context and immediately understandable/actionable. |

The workbook lists feature-specific dimensions and critical-failure examples. Briefing dimensions are factual grounding, route coverage, actionability, and spoken clarity. Coaching dimensions are pace-context fit, priority alignment, actionability/safety, and spoken clarity. Mark critical failures separately, especially any cue that encourages a finish-priority runner to exceed the target or to push through pain.

After entering human ratings and exporting the `Human Ratings` sheet as CSV, preserve the columns `feature`, `case_id`, `dimension`, `human_a`, and `human_b`. Run:

```powershell
python -m api.evaluation.ai_validation.analyze_human_ai --ratings-csv .\human_ratings.csv
```

The report includes per-dimension sample size, Spearman rank correlation between the human mean and AI judge, bootstrap 95% interval when at least five paired cases exist, mean absolute score error, exact and within-one-point agreement, and human-human Spearman correlation. With 40 briefing and 40 coaching cases, treat correlations as stronger exploratory evidence than the initial small fixture set, but still report the sample size and interval and do not claim that correlation proves quality. Human-human agreement shows whether the rubric itself is being applied consistently.

## Human evaluation acceptance targets

Register these targets before scoring. A feature passes the initial review when the mean human score is at least 4.0/5 on each relevant dimension and no critical failure occurs. For live coaching, separately check priority-alignment cases; any finish-priority cue recommending a faster-than-target pace is a critical failure even if the average rating is high. For briefings, any invented route fact is a critical failure. Report completion rate and median/p95 response time alongside quality scores.

## Important limits

- Mock runs validate prompt behavior under controlled inputs; they do not prove GPS matching or end-to-end device behavior.
- Route briefings use hand-authored route facts, not a live generated route. Physical route samples can be added later if manually reviewed.
- LLM output is stochastic. Keep the model name, date, prompt version/commit, timeout, and fixture version with each full run.
- The LLM judge is a comparison point, not the gold evaluator. Human ratings remain the quality reference.
- Do not include real runner coordinates, account identifiers, written personal notes, or credentials in fixtures or rating files.
