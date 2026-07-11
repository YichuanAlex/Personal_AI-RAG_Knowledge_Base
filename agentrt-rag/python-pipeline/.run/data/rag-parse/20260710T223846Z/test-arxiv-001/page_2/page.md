<div style="text-align: center;"><img src="imgs/img_in_image_box_93_103_1125_446.jpg" alt="Image" width="84%" /></div>


<div style="text-align: center;">Figure 1: Overview of SourceGuard-Gait. Heterogeneous public gait sources are first passed through a metadata-filtered movement interface, summarized into a source-modality-label support matrix, encoded by modality-specific branches, and evaluated through screening, calibration, worst-stratum, and frozen source-probe readouts. Conditional source suppression is interpreted only where comparable support exists.</div>


bounded invariance protocol centered on the support matrix. The matrix gates adversarial source suppression and distribution alignment, keeps unsupported strata in screening learning, and converts missing cross-source evidence into explicit support-gap reports.

Third, it evaluates the method with checks matched to the claim. We report held-out screening performance, modality-and source-stratified behavior, calibration, worst-stratum performance, frozen source-probe accuracy, multi-seed stability, leave-one-source-out transfer, and negative controls including source-only, modality-only, label-permutation, within-source, and matched-source checks.

## Related Work

## Gait Representation Learning

Template-based methods such as Gait Energy Images compress a sequence into a compact representation for identity recognition (Han and Bhanu 2006). GaitSet treats gait as an unordered set of silhouettes and improves cross-view recognition by aggregating frame-level features (Chao et al. 2019). GaitPart further models body parts for fine-grained gait representation (Fan et al. 2020). These methods show that silhouette structure can support robust gait features. Clinical screening under cross-source label entanglement adds a different requirement: the representation must be evaluated under source, modality, and label support constraints.

## Clinical Gait Benchmarks

Recent clinical gait resources increasingly emphasize cross-source evaluation. CARE-PD frames Parkinsonian gait assessment around multi-site data, while WearGait-PD provides wearable recordings for Parkinson's disease and controls (Adeli et al. 2025; U.S. Food and Drug Administration 2024). Video-based pathological gait resources such as GAVD and skeleton gait-energy work show that public videos contain clinically relevant movement patterns (Ranjan et al. 2025; Loureiro and Correia 2020). Health&Gait and D-Gait add controlled visual gait sequences with functional or risk-related labels (Zafra-Palma et al. 2025; Liu et al. 2024).

Broader gait repositories indexed by IAPR add scale, views, clothing, occlusion, age, and sensor diversity, but most of them provide identity or covariate labels rather than clinical labels. We therefore use clinically labeled sources for screening and reserve recognition-only sources for representation pretraining or acquisition-robustness analysis.



## Domain Generalization and Support-Admissible Invariance

Domain-adversarial learning encourages domain-invariant features through a gradient reversal layer (Ganin et al. 2016), and CDAN conditions adversarial alignment on classifier information (Long et al. 2018). GroupDRO improves worst-group performance under group shifts (Sagawa et al. 2020), while IRM and REx motivate invariance across environments (Arjovsky et al. 2019; Krueger et al. 2021). Benchmark studies show that out-of-distribution gains are fragile in practice (Gulrajani and Lopez-Paz 2021; Koh et al. 2021), and style-shift regularization provides another route to domain generalization (Zhou et al. 2021). Distribution alignment methods such as CORAL and MMD reduce feature-level discrepancies (Sun and Saenko 2016; Gretton et al. 2012). SourceGuard-Gait adapts these ideas through a support-admissibility test: each source-suppression term is interpreted according to observed source-modality-label support. The supplement further positions this contract relative to medical generalization surveys, causal healthcare shift frameworks, and factorized pretraining.

## Problem Formulation

Public-source gait learning is often described as a data-scarcity problem, but the more consequential difficulty is structural. The sources used in this project differ in sample count, sensing modality, label convention, acquisition protocol, subject population, and preprocessing pipeline. The complete task is to learn a movement-based screen-negative/screen-positive predictor from these heterogeneous records while making only those source-suppression claims.