# Immediate Actions - High-Value Files

Based on AST analysis, here are the concrete next steps.

## Summary

- **Files Present:** 3/7 (42.9%)
- **Function parity:** 27/110 matched (target 32) — 24.5%
- **Class/type parity:** 4/8 matched (target 6) — 50.0%
- **Combined symbol parity:** 31/118 matched (target 38) — 26.3%
- **Average inline-code cosine:** 0.05 (function body across 3 matched files)
- **Average documentation cosine:** 0.49 (doc text across 3 matched files)
- **Cheat-zeroed Files:** 2
- **Critical Issues:** 3 files with <0.60 function similarity
- **Needs Review:** 0 files with 0.60-0.84 function similarity
- **Excellent:** 0 files with >=0.85 function similarity

## Priority 1: Fix Incomplete High-Dependency Files

No incomplete high-dependency files detected.

## Priority 2: Port Missing High-Value Files

Critical missing files (>10 dependencies):

No missing high-value files detected.

## Detailed Work Items

Every matched file is listed below with function and type symbol parity.

### 1. error

- **Target:** `walkdir.Error`
- **Similarity:** 0.16
- **Dependents:** 3
- **Priority Score:** 3011608.5
- **Functions:** 13/14 matched (target 15)
- **Missing functions:** `fmt`
- **Types:** 2/2 matched (target 4)
- **Missing types:** _none_

### 2. dent

- **Target:** `walkdir.DirEntry [ZERO]`
- **Similarity:** 0.00
- **Dependents:** 0
- **Priority Score:** 82310.0
- **Functions:** 13/21 matched (target 15)
- **Missing functions:** `metadata_internal`, `from_entry`, `from_entry`, `from_path`, `from_path`, `clone`, `clone`, `fmt`
- **Types:** 2/2 matched
- **Missing types:** _none_

### 3. util

- **Target:** `walkdir.Util [ZERO]`
- **Similarity:** 0.00
- **Dependents:** 0
- **Priority Score:** 20310.0
- **Functions:** 1/3 matched (target 2)
- **Missing functions:** `device_num`, `device_num`
- **Types:** 0/0 matched
- **Missing types:** _none_

## Success Criteria

For each file to be considered "complete":
- **Similarity ≥ 0.85** (Excellent threshold)
- All public APIs ported
- All tests ported
- Documentation ported
- port-lint header present

## Reexport / Wiring Modules

These files match `reexport_modules` patterns in `.ast_distance_config.json`. They are filtered out of
normal priority and missing-file ladders because they are wiring
modules, not direct logic ports. Consult them for call-site routing;
do not treat them as the next implementation target by default.

### Missing

| Source | Expected target | Deps | Source path | Expected path |
|--------|-----------------|------|-------------|---------------|
| `lib` | `Lib` | 0 | `lib.rs` | `Lib.kt` |
| `tests.mod` | `tests.Mod` | 0 | `tests/mod.rs` | `tests/Mod.kt` |

