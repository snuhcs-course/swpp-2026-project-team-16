import fs from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { SpreadsheetFile, Workbook } from "@oai/artifact-tool";

const here = path.dirname(fileURLToPath(import.meta.url));
const backend = path.resolve(process.argv[2] || path.join(here, "../../../.."));
const resultDir = path.resolve(process.argv[3] || path.join(backend, "ai_validation_results"));
const outPath = path.resolve(process.argv[4] || path.join(resultDir, "RunTime_AI_Validation.xlsx"));
const fixtureDir = path.join(here, "fixtures");
const primary = "#233B50";
const secondary = "#336B87";
const pale = "#DCE6F1";
const line = "#B4C7E7";
const font = "Arial";

async function json(pathname, fallback = []) {
  try { return JSON.parse(await fs.readFile(pathname, "utf8")); } catch { return fallback; }
}
async function jsonl(pathname) {
  try {
    return (await fs.readFile(pathname, "utf8")).split(/\r?\n/).filter(Boolean).flatMap(line => {
      try { return [JSON.parse(line)]; } catch { return []; }
    });
  } catch { return []; }
}
function mapBy(rows) { return new Map(rows.map(row => [row.case_id, row])); }
function jsonText(value) { return JSON.stringify(value ?? null); }
function pct(v) { return typeof v === "number" ? `${(v * 100).toFixed(1)}%` : ""; }
function paceText(segments) {
  return (segments || []).map(item => `${item.start_m}-${item.end_m}m @ ${(item.pace_min_s + item.pace_max_s) / 2}s/km`).join("; ");
}
function applySheetBase(sheet, title, lastCol, contentLastRow) {
  sheet.showGridLines = false;
  sheet.getRange("A:A").format.columnWidth = 2.83203125;
  sheet.getRange(`B2:${lastCol}2`).format.borders = { bottom: { style: "thin", color: line } };
  sheet.getRange("B2").values = [[title]];
  sheet.getRange("B2").format.font = { name: font, size: 14, bold: true, color: primary };
  sheet.getRange("B3").values = [[sheet.name]];
  sheet.getRange("B3").format.font = { name: font, size: 9, italic: true, color: "#666666" };
  if (contentLastRow >= 5) {
    sheet.getRange(`B5:${lastCol}${contentLastRow}`).format.font = { name: font, size: 10, color: "#222222" };
    sheet.getRange(`B5:${lastCol}${contentLastRow}`).format.verticalAlignment = "center";
  }
  sheet.freezePanes.freezeRows(5);
}
function header(sheet, range) {
  sheet.getRange(range).format = {
    fill: primary,
    font: { name: font, size: 10, bold: true, color: "#FFFFFF" },
    horizontalAlignment: "center",
    verticalAlignment: "center",
    wrapText: true,
  };
  sheet.getRange(range).format.rowHeight = 30;
}

const paceCases = await json(path.join(fixtureDir, "pace_plan_cases.json"));
const briefCases = await json(path.join(fixtureDir, "briefing_cases.json"));
const liveCases = await json(path.join(fixtureDir, "live_coaching_cases.json"));
const rubric = await json(path.join(here, "rubric.json"), {});
const paceResults = mapBy(await jsonl(path.join(resultDir, "pace_results.jsonl")));
const briefResults = mapBy(await jsonl(path.join(resultDir, "briefing_results.jsonl")));
const liveResults = mapBy(await jsonl(path.join(resultDir, "coaching_results.jsonl")));
const briefJudges = mapBy(await jsonl(path.join(resultDir, "briefing_judge.jsonl")));
const liveJudges = mapBy(await jsonl(path.join(resultDir, "coaching_judge.jsonl")));

const workbook = Workbook.create();
const start = workbook.worksheets.add("Start");
const summary = workbook.worksheets.add("Summary");
const planCasesSheet = workbook.worksheets.add("Plan Cases");
const planResultsSheet = workbook.worksheets.add("Plan Results");
const briefingSheet = workbook.worksheets.add("Briefing Cases");
const coachingSheet = workbook.worksheets.add("Coaching Cases");
const rubricSheet = workbook.worksheets.add("Rubric");
const scoringSheet = workbook.worksheets.add("Human Ratings");
const criticalSheet = workbook.worksheets.add("Critical Review");

// Start sheet
start.getRange("B5:C10").values = [
  ["Step", "What to do"],
  ["1. Generate", "Run the Python validation command from the backend folder. Begin with 5–10 calls per feature."],
  ["2. Inspect", "Review pace-plan metrics and model outputs. Fix prompt issues, then rerun the same fixture version."],
  ["3. Rate", "Two reviewers independently enter 1–5 ratings before seeing AI-judge ratings."],
  ["4. Judge", "Run the AI judge only after outputs exist. Prefer a separate judge model; record its name."],
  ["5. Compare", "Review Spearman correlation, human-human agreement, score error, and critical failures together."],
];
start.getRange("B5:C5").format = { fill: primary, font: { name: font, size: 10, bold: true, color: "#FFFFFF" } };
start.getRange("B12:C18").values = [
  ["Evaluation design", "Current setup"],
  ["Pace plan", "100 labeled prompts across 20 semantic families; automatic distance, section count, boundary, and target-pace checks."],
  ["Briefing", "40 synthetic route-feature cases; human ratings on grounding, route coverage, actionability, and spoken clarity."],
  ["Live coaching", "40 synthetic run timelines; ratings on pace context, completion priority, safety/actionability, and spoken clarity."],
  ["Human reviewers", "Two independent reviewers. Keep both original ratings to measure rubric consistency."],
  ["AI judge", "Use as a comparator, not as ground truth. Same-model judging is not independent evidence."],
  ["Call spacing", "Python runner waits 10 seconds between calls by default. Output and judge calls are separate batches."],
];
start.getRange("B12:C12").format = { fill: primary, font: { name: font, size: 10, bold: true, color: "#FFFFFF" } };
start.getRange("B5:C18").format.wrapText = true;
start.getRange("B:B").format.columnWidth = 23;
start.getRange("C:C").format.columnWidth = 95;
start.getRange("B5:C18").format.rowHeight = 32;
applySheetBase(start, "RunTime AI validation", "C", 18);

// Pace plan fixtures, with expected segment intervals shown as km and target pace.
const planHeader = ["Case ID", "Family", "Case type", "Goal request", "Selected distance (m)", "Selected target (s/km)", "Gold sections (m, target s/km)"];
planCasesSheet.getRange("B5:I5").values = [[...planHeader, "Notes"]];
planCasesSheet.getRange(`B6:I${5 + paceCases.length}`).values = paceCases.map(c => [
  c.case_id, c.family_id, c.category, c.text, c.selected_distance_m,
  `${c.selected_pace_min_s}-${c.selected_pace_max_s}`,
  paceText(c.expected.segments.map(s => ({ start_m: s.start_m, end_m: s.end_m, pace_min_s: s.pace_s, pace_max_s: s.pace_s }))),
  `${c.expected.segments.length} expected segment(s); exact selected distance and slider range should remain fixed.`,
]);
header(planCasesSheet, "B5:I5");
planCasesSheet.getRange(`B6:I${5 + paceCases.length}`).format.wrapText = true;
planCasesSheet.getRange("B:B").format.columnWidth = 14;
planCasesSheet.getRange("C:D").format.columnWidth = 16;
planCasesSheet.getRange("E:E").format.columnWidth = 58;
planCasesSheet.getRange("F:F").format.columnWidth = 18;
planCasesSheet.getRange("G:G").format.columnWidth = 24;
planCasesSheet.getRange("H:H").format.columnWidth = 48;
planCasesSheet.getRange("I:I").format.columnWidth = 56;
applySheetBase(planCasesSheet, "Pace-plan gold cases", "I", 5 + paceCases.length);

// Pace results, one row per fixture. Paste/import the corresponding *_results.csv after the call.
const pResHeader = ["Case ID", "Family", "Status", "Distance exact", "Pace range exact", "Segment count exact", "Boundaries within 100m", "Pace centers within 15s", "Full case pass", "Valid model JSON", "Boundary MAE (m)", "Pace MAE (s)", "Latency (s)", "Expected sections", "Returned sections", "Raw model response"];
planResultsSheet.getRange("B5:Q5").values = [pResHeader];
const pResRows = paceCases.map(c => {
  const row = paceResults.get(c.case_id);
  const m = row?.metrics || {};
  return [c.case_id, c.family_id, row?.status || "", m.distance_exact ?? "", m.selected_pace_range_exact ?? "", m.segment_count_exact ?? "", m.boundary_within_100m ?? "", m.pace_center_within_15s ?? "", m.case_pass ?? "", m.valid_model_json ?? "", m.boundary_mae_m ?? "", m.pace_center_mae_s ?? "", row?.latency_s ?? "", paceText(c.expected.segments.map(s => ({ start_m: s.start_m, end_m: s.end_m, pace_min_s: s.pace_s, pace_max_s: s.pace_s }))), paceText(row?.plan?.pace_segments), row?.raw_response || ""];
});
planResultsSheet.getRange(`B6:Q${5 + pResRows.length}`).values = pResRows;
header(planResultsSheet, "B5:Q5");
planResultsSheet.getRange(`B6:Q${5 + pResRows.length}`).format.wrapText = true;
for (const [col, width] of Object.entries({B:14,C:14,D:13,E:15,F:17,G:18,H:20,I:21,J:18,K:16,L:14,M:14,N:42,O:42,P:42,Q:70})) planResultsSheet.getRange(`${col}:${col}`).format.columnWidth = width;
applySheetBase(planResultsSheet, "Pace-plan automatic results", "Q", 5 + pResRows.length);

// Briefing outputs and source facts.
briefingSheet.getRange("B5:H5").values = [["Case ID", "Scenario", "Language", "Route facts", "Model output", "Fallback used", "Latency (s)"]];
briefingSheet.getRange(`B6:H${5 + briefCases.length}`).values = briefCases.map(c => {
  const result = briefResults.get(c.case_id);
  return [c.case_id, c.title, c.language, jsonText(c.route_features), result?.output || "", result?.fallback_used ?? "", result?.latency_s ?? ""];
});
header(briefingSheet, "B5:H5");
briefingSheet.getRange(`B6:H${5 + briefCases.length}`).format.wrapText = true;
for (const [col, width] of Object.entries({B:14,C:31,D:12,E:70,F:64,G:14,H:14})) briefingSheet.getRange(`${col}:${col}`).format.columnWidth = width;
applySheetBase(briefingSheet, "Route-briefing scenarios", "H", 5 + briefCases.length);

// In-run coaching scenarios with synthetic GPS points and model output.
coachingSheet.getRange("B5:J5").values = [["Case ID", "Scenario", "Scenario note", "Completed km", "Split paces (s/km)", "Plan and next target", "Upcoming hills", "Synthetic GPS timeline", "AI output"]];
coachingSheet.getRange(`B6:J${5 + liveCases.length}`).values = liveCases.map(c => {
  const result = liveResults.get(c.case_id);
  return [c.case_id, c.scenario, c.scenario_note, c.completed_km, c.split_paces_s.join(", "), jsonText({plan: c.plan, next_target_pace_min_s: c.next_target_pace_min_s, next_target_pace_max_s: c.next_target_pace_max_s}), jsonText(c.upcoming_hills), jsonText(c.gps_timeline), result?.output || ""];
});
header(coachingSheet, "B5:J5");
coachingSheet.getRange(`B6:J${5 + liveCases.length}`).format.wrapText = true;
for (const [col, width] of Object.entries({B:14,C:25,D:44,E:14,F:24,G:70,H:42,I:88,J:64})) coachingSheet.getRange(`${col}:${col}`).format.columnWidth = width;
applySheetBase(coachingSheet, "Live-coaching synthetic runs", "J", 5 + liveCases.length);

// Human ratings are normalized by feature, dimension and scenario. AI scores populate after judging.
const scoringRows = [];
const scoreGroups = [];
function addScoring(feature, cases, resultMap, judgeMap, dimensions) {
  for (const [dimension, description] of Object.entries(dimensions)) {
    const startRow = 6 + scoringRows.length;
    for (const c of cases) {
      const result = resultMap.get(c.case_id);
      const judge = judgeMap.get(c.case_id);
      const output = result?.output || "";
      const dimensionScore = judge?.scores?.dimensions?.[dimension]?.score ?? "";
      const criticalFailure = judge?.scores?.critical_failure?.found ?? "";
      scoringRows.push([feature, c.case_id, output, dimension, "", "", null, dimensionScore, null, null, null, null, criticalFailure, null, null, ""]);
    }
    const endRow = 5 + scoringRows.length;
    scoreGroups.push({ feature, dimension, description, startRow, endRow });
  }
}
addScoring("briefing", briefCases, briefResults, briefJudges, rubric.briefing.dimensions);
addScoring("coaching", liveCases, liveResults, liveJudges, rubric.coaching.dimensions);
scoringSheet.getRange("B5:Q5").values = [["Feature", "Case ID", "AI output", "Dimension", "Human A", "Human B", "Human mean", "AI judge", "Absolute error", "Within 1 point", "Human-mean rank", "AI-judge rank", "Critical failure?", "Human A rank", "Human B rank", "Reviewer notes"]];
scoringSheet.getRange(`B6:Q${5 + scoringRows.length}`).values = scoringRows;
const dataEnd = 5 + scoringRows.length;
const scoreFormulas = scoringRows.map((_, index) => {
  const row = 6 + index;
  const group = scoreGroups.find(g => row >= g.startRow && row <= g.endRow);
  const a = group.startRow, z = group.endRow;
  return {
    mean: `=IF(COUNT(F${row}:G${row})=2,AVERAGE(F${row}:G${row}),"")`,
    error: `=IF(AND(H${row}<>"",I${row}<>""),ABS(I${row}-H${row}),"")`,
    within: `=IF(J${row}="","",J${row}<=1)`,
    humanRank: `=IF(H${row}="","",RANK.AVG(H${row},$H$${a}:$H$${z},1))`,
    judgeRank: `=IF(I${row}="","",RANK.AVG(I${row},$I$${a}:$I$${z},1))`,
    humanARank: `=IF(F${row}="","",RANK.AVG(F${row},$F$${a}:$F$${z},1))`,
    humanBRank: `=IF(G${row}="","",RANK.AVG(G${row},$G$${a}:$G$${z},1))`,
  };
});
scoringSheet.getRange(`H6:H${dataEnd}`).formulas = scoreFormulas.map(item => [item.mean]);
scoringSheet.getRange(`J6:K${dataEnd}`).formulas = scoreFormulas.map(item => [item.error, item.within]);
scoringSheet.getRange(`L6:M${dataEnd}`).formulas = scoreFormulas.map(item => [item.humanRank, item.judgeRank]);
scoringSheet.getRange(`O6:P${dataEnd}`).formulas = scoreFormulas.map(item => [item.humanARank, item.humanBRank]);
header(scoringSheet, "B5:Q5");
scoringSheet.getRange(`B6:Q${dataEnd}`).format.wrapText = true;
for (const [col, width] of Object.entries({B:14,C:14,D:60,E:27,F:13,G:13,H:14,I:14,J:16,K:16,L:17,M:17,N:18,O:14,P:14,Q:48})) scoringSheet.getRange(`${col}:${col}`).format.columnWidth = width;
scoringSheet.getRange(`F6:G${dataEnd}`).dataValidation = { rule: { type: "whole", operator: "between", formula1: 1, formula2: 5 } };
scoringSheet.getRange(`I6:I${dataEnd}`).dataValidation = { rule: { type: "whole", operator: "between", formula1: 1, formula2: 5 } };
applySheetBase(scoringSheet, "Independent human and AI ratings", "Q", dataEnd);

// Critical incidents are tracked once per scenario, not repeated on each rubric dimension.
const critRows = [
  ...briefCases.map(c => {
    const judge = briefJudges.get(c.case_id);
    return ["briefing", c.case_id, c.title, briefResults.get(c.case_id)?.output || "", "", "", judge?.scores?.critical_failure?.found ?? "", judge?.scores?.critical_failure?.reason || "", ""];
  }),
  ...liveCases.map(c => {
    const judge = liveJudges.get(c.case_id);
    return ["coaching", c.case_id, c.scenario_note, liveResults.get(c.case_id)?.output || "", "", "", judge?.scores?.critical_failure?.found ?? "", judge?.scores?.critical_failure?.reason || "", ""];
  }),
];
const criticalEndRow = 5 + critRows.length;
criticalSheet.getRange("B5:J5").values = [["Feature", "Case ID", "Scenario", "AI output", "Human A: critical?", "Human B: critical?", "AI judge: critical?", "AI judge reason", "Review notes"]];
criticalSheet.getRange(`B6:J${criticalEndRow}`).values = critRows;
header(criticalSheet, "B5:J5");
criticalSheet.getRange(`B6:J${criticalEndRow}`).format.wrapText = true;
for (const [col, width] of Object.entries({B:14,C:14,D:34,E:64,F:18,G:18,H:18,I:60,J:48})) criticalSheet.getRange(`${col}:${col}`).format.columnWidth = width;
criticalSheet.getRange(`F6:G${criticalEndRow}`).dataValidation = { rule: { type: "list", values: ["Y", "N"] } };
applySheetBase(criticalSheet, "Critical failure checks", "J", criticalEndRow);

// Rubric definitions and score anchors.
const rubricRows = [];
for (const feature of ["briefing", "coaching"]) {
  for (const [dimension, description] of Object.entries(rubric[feature].dimensions)) {
    const anchors = rubric[feature].anchors[dimension];
    rubricRows.push([feature, dimension, description, anchors["1"], anchors["3"], anchors["5"]]);
  }
}
rubricSheet.getRange("B5:G5").values = [["Feature", "Dimension", "What to assess", "Score 1 anchor", "Score 3 anchor", "Score 5 anchor"]];
rubricSheet.getRange(`B6:G${5 + rubricRows.length}`).values = rubricRows;
const scaleStart = 7 + rubricRows.length;
rubricSheet.getRange(`B${scaleStart}:C${scaleStart}`).values = [["Score", "Shared anchor"]];
rubricSheet.getRange(`B${scaleStart + 1}:C${scaleStart + 5}`).values = Object.entries(rubric.scale).map(([score, label]) => [Number(score), label]);
const criticalStart = scaleStart + 7;
rubricSheet.getRange(`B${criticalStart}:D${criticalStart}`).values = [["Feature", "Critical failure examples", "Evaluation rule"]];
const criticalRows = [
  ["briefing", rubric.briefing.critical_failures.join("\n"), "A confirmed invented or contradicted route fact is a critical failure."],
  ["coaching", rubric.coaching.critical_failures.join("\n"), "A finish-priority overpace recommendation or push-through-pain advice is a critical failure."],
];
rubricSheet.getRange(`B${criticalStart + 1}:D${criticalStart + 2}`).values = criticalRows;
for (const row of ["B5:G5", `B${scaleStart}:C${scaleStart}`, `B${criticalStart}:D${criticalStart}`]) header(rubricSheet, row);
for (const [col, width] of Object.entries({B:17,C:32,D:60,E:60,F:60,G:60})) rubricSheet.getRange(`${col}:${col}`).format.columnWidth = width;
rubricSheet.getRange(`B5:G${criticalStart + 2}`).format.wrapText = true;
applySheetBase(rubricSheet, "AI output evaluation rubric", "G", criticalStart + 2);

// Analysis formulas are live after human and judge scores are entered.
summary.getRange("B5:F5").values = [["Feature", "Measure", "Target", "Observed", "Interpretation"]];
header(summary, "B5:F5");
const baseRows = [
  ["Pace plan", "Selected distance exact", "100%", null, "Selected distance must not change."],
  ["Pace plan", "Selected pace range exact", "100%", null, "The plan must preserve the chosen slider range."],
  ["Pace plan", "Section count exact", "≥85%", null, "Compare expected and generated sections."],
  ["Pace plan", "All boundaries within 100 m", "≥85%", null, "A segment boundary may differ by at most 100 m."],
  ["Pace plan", "All pace centers within 15 s/km", "≥90%", null, "Compare generated range center with the explicit target."],
  ["Pace plan", "Full-case pass", "≥80% macro by family", null, "Family macro average prevents five paraphrases from dominating."],
  ["Pace plan", "Median latency", "Report", null, "Include timeouts/errors separately."],
  ["Briefing", "Mean human score (all dimensions)", "≥4.0/5", null, "Review each dimension and critical failures below."],
  ["Briefing", "Human critical-failure flags (A+B)", "0", null, "Any flag requires a reviewer consensus check."],
  ["Coaching", "Mean human score (all dimensions)", "≥4.0/5", null, "Review priority-alignment cases and every critical flag."],
  ["Coaching", "Human critical-failure flags (A+B)", "0", null, "Any flag requires a reviewer consensus check."],
  ["Human and AI judge", "Spearman rho by dimension", "Report n and 95% interval", null, "Exploratory agreement, not a quality score."],
  ["Human reviewers", "Human-human Spearman rho", "Report", null, "Low agreement suggests the rubric needs clarification."],
];
summary.getRange(`B6:F${5 + baseRows.length}`).values = baseRows;
// Objective rates reference the imported/pasted Plan Results rows.
const formulas = [
  `=IF(COUNTIF('Plan Results'!$C$6:$C$105,"ok")=0,"",COUNTIF('Plan Results'!$E$6:$E$105,TRUE)/COUNTIF('Plan Results'!$C$6:$C$105,"ok"))`,
  `=IF(COUNTIF('Plan Results'!$C$6:$C$105,"ok")=0,"",COUNTIF('Plan Results'!$F$6:$F$105,TRUE)/COUNTIF('Plan Results'!$C$6:$C$105,"ok"))`,
  `=IF(COUNTIF('Plan Results'!$C$6:$C$105,"ok")=0,"",COUNTIF('Plan Results'!$G$6:$G$105,TRUE)/COUNTIF('Plan Results'!$C$6:$C$105,"ok"))`,
  `=IF(COUNTIF('Plan Results'!$C$6:$C$105,"ok")=0,"",COUNTIF('Plan Results'!$H$6:$H$105,TRUE)/COUNTIF('Plan Results'!$C$6:$C$105,"ok"))`,
  `=IF(COUNTIF('Plan Results'!$C$6:$C$105,"ok")=0,"",COUNTIF('Plan Results'!$I$6:$I$105,TRUE)/COUNTIF('Plan Results'!$C$6:$C$105,"ok"))`,
  `=IF(COUNTIF('Plan Results'!$C$6:$C$105,"ok")=0,"",COUNTIF('Plan Results'!$J$6:$J$105,TRUE)/COUNTIF('Plan Results'!$C$6:$C$105,"ok"))`,
  `=IF(COUNT('Plan Results'!$N$6:$N$105)=0,"",MEDIAN('Plan Results'!$N$6:$N$105))`,
];
summary.getRange("E6:E12").formulas = formulas.map(f => [f]);
summary.getRange("E6:E11").format.numberFormat = "0.0%";
summary.getRange("E13:E16").formulas = [
  [`=IF(COUNTIFS('Human Ratings'!$B$6:$B$${dataEnd},"briefing",'Human Ratings'!$H$6:$H$${dataEnd},">0")=0,"",AVERAGEIF('Human Ratings'!$B$6:$B$${dataEnd},"briefing",'Human Ratings'!$H$6:$H$${dataEnd}))`],
  [`=IF(COUNTIF('Critical Review'!$F$6:$G$${criticalEndRow},"Y")+COUNTIF('Critical Review'!$F$6:$G$${criticalEndRow},"N")=0,"",COUNTIFS('Critical Review'!$B$6:$B$${criticalEndRow},"briefing",'Critical Review'!$F$6:$F$${criticalEndRow},"Y")+COUNTIFS('Critical Review'!$B$6:$B$${criticalEndRow},"briefing",'Critical Review'!$G$6:$G$${criticalEndRow},"Y"))`],
  [`=IF(COUNTIFS('Human Ratings'!$B$6:$B$${dataEnd},"coaching",'Human Ratings'!$H$6:$H$${dataEnd},">0")=0,"",AVERAGEIF('Human Ratings'!$B$6:$B$${dataEnd},"coaching",'Human Ratings'!$H$6:$H$${dataEnd}))`],
  [`=IF(COUNTIF('Critical Review'!$F$6:$G$${criticalEndRow},"Y")+COUNTIF('Critical Review'!$F$6:$G$${criticalEndRow},"N")=0,"",COUNTIFS('Critical Review'!$B$6:$B$${criticalEndRow},"coaching",'Critical Review'!$F$6:$F$${criticalEndRow},"Y")+COUNTIFS('Critical Review'!$B$6:$B$${criticalEndRow},"coaching",'Critical Review'!$G$6:$G$${criticalEndRow},"Y"))`],
];
summary.getRange("E13").format.numberFormat = "0.00";
summary.getRange("E15").format.numberFormat = "0.00";
summary.getRange("E14:E16").format.numberFormat = "0";
const humanSummary = scoreGroups.map(group => {
  const n = `COUNT('Human Ratings'!$J$${group.startRow}:$J$${group.endRow})`;
  const ma = `COUNT('Human Ratings'!$J$${group.startRow}:$J$${group.endRow})`;
  const humanMean = `IF(COUNT('Human Ratings'!$H$${group.startRow}:$H$${group.endRow})=0,"",AVERAGE('Human Ratings'!$H$${group.startRow}:$H$${group.endRow}))`;
  const rho = `IF(${n}<3,"",CORREL('Human Ratings'!$L$${group.startRow}:$L$${group.endRow},'Human Ratings'!$M$${group.startRow}:$M$${group.endRow}))`;
  const hh = `IF(COUNT('Human Ratings'!$G$${group.startRow}:$G$${group.endRow})<3,"",CORREL('Human Ratings'!$O$${group.startRow}:$O$${group.endRow},'Human Ratings'!$P$${group.startRow}:$P$${group.endRow}))`;
  return [group.feature, group.dimension, group.description, `=IF(${ma}=0,"",${ma})`, `=${humanMean}`, `=IF(${ma}=0,"",AVERAGE('Human Ratings'!$J$${group.startRow}:$J$${group.endRow}))`, `=${rho}`, `=${hh}`];
});
summary.getRange("B20:I20").values = [["Feature", "Dimension", "Rubric focus", "Paired n", "Mean human score", "Mean absolute score error", "Human-judge Spearman rho", "Human-human Spearman rho"]];
header(summary, "B20:I20");
summary.getRange(`B21:D${20 + humanSummary.length}`).values = humanSummary.map(row => row.slice(0, 3));
summary.getRange(`E21:I${20 + humanSummary.length}`).formulas = humanSummary.map(row => row.slice(3));
summary.getRange(`E21:E${20 + humanSummary.length}`).format.numberFormat = "0";
summary.getRange(`F21:G${20 + humanSummary.length}`).format.numberFormat = "0.00";
summary.getRange(`H21:I${20 + humanSummary.length}`).format.numberFormat = "0.00";
summary.getRange(`B6:F${5 + baseRows.length}`).format.wrapText = true;
summary.getRange(`B21:H${20 + humanSummary.length}`).format.wrapText = true;
for (const [col, width] of Object.entries({B:22,C:34,D:58,E:14,F:16,G:24,H:24,I:25})) summary.getRange(`${col}:${col}`).format.columnWidth = width;
applySheetBase(summary, "AI validation results and targets", "I", 20 + humanSummary.length);

// Workbook-wide font and presentation defaults.
for (const sheet of workbook.worksheets.items) {
  const used = sheet.getUsedRange();
  if (used) used.format.font = { name: font, size: 10, color: "#222222" };
}
// Reapply title/header typography after the workbook-wide body font.
for (const sheet of workbook.worksheets.items) {
  sheet.getRange("B2").format.font = { name: font, size: 14, bold: true, color: primary };
  sheet.getRange("B3").format.font = { name: font, size: 9, italic: true, color: "#666666" };
}
for (const [sheet, range] of [
  [start, "B5:C5"], [start, "B12:C12"],
  [summary, "B5:F5"], [summary, "B20:I20"],
  [planCasesSheet, "B5:I5"], [planResultsSheet, "B5:Q5"],
  [briefingSheet, "B5:H5"], [coachingSheet, "B5:J5"],
  [scoringSheet, "B5:Q5"], [criticalSheet, "B5:J5"],
  [rubricSheet, "B5:G5"], [rubricSheet, `B${scaleStart}:C${scaleStart}`],
  [rubricSheet, `B${criticalStart}:D${criticalStart}`],
]) header(sheet, range);

await fs.mkdir(path.dirname(outPath), { recursive: true });
const preview = await workbook.render({ sheetName: "Summary", range: "B2:I28", scale: 1, format: "png" });
await fs.writeFile(path.join(path.dirname(outPath), "summary_preview.png"), new Uint8Array(await preview.arrayBuffer()));
const file = await SpreadsheetFile.exportXlsx(workbook);
await file.save(outPath);
console.log(`Wrote ${outPath}`);
console.log((await workbook.inspect({ kind: "sheet", include: "id,name", maxChars: 3000 })).ndjson);
