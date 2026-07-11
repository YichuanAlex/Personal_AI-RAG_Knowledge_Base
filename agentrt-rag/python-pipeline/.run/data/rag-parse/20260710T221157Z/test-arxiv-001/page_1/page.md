arXiv:submit/7802412 [cs.AI] 10 Jul 2026

# SourceGuard-Gait: Claim-Bounded Invariance for Heterogeneous Public-Source Abnormal-Gait Screening

Zixi Jiang $ ^{1} $, Kexin Cao $ ^{2} $, Sicheng Wu $ ^{3} $

 $ ^{1} $Holcombe Department of Electrical and Computer Engineering, Clemson University

 $ ^{2} $ByteDance

 $ ^{3} $Department of Mathematics, College of Science, Purdue University zixij@clemson.edu, caokexin.61@bytedance.com, wu2404@purdue.edu

## Abstract

Public gait resources are increasingly assembled from non-paired wearable, video, silhouette, skeleton, and mesh sources. Their central difficulty is support admissibility: source suppression is empirically meaningful only in label-modality strata where comparable cross-source support exists. In single-source strata, forcing invariance can erase abnormal-gait evidence and overstate robustness. We study this setting as a claim-bounded invariance protocol after normalizing predictive inputs into IMU trajectories and multi-view gait sequences. SourceGuard-Gait uses a source-modality-label support matrix computed from the training split to decide when source suppression and distribution alignment are admissible, then audits frozen embeddings for residual source recoverability. Evaluation combines held-out screening performance, source-, modality-, and condition-family-stratified behavior, support-gap reporting, conditional source-probe evaluation, multi-seed stability, leave-one-source-out transfer, and negative controls. The framework makes the boundary of each source-suppression claim explicit, clarifies which strata support source-aware evidence, improves screening F1, screen-positive recall, calibration, and worst-stratum behavior in most comparisons, and reports residual source information rather than claiming a source-free representation.

## Introduction

Gait is an informative behavioral signal for neurological and mobility assessment, but public abnormal-gait data rarely form a clean supervised benchmark. The sources used here span wearable Parkinsonian recordings from WearGait-PD (U.S. Food and Drug Administration 2024), biometric visual gait sequences from CASIA-B (Yu, Tan, and Tan 2006; Institute of Automation, Chinese Academy of Sciences 2016), video-based GAIT-IT (Instituto de Telecomunicacoes n.d.b) and GAIT-IST (Instituto de Telecomunicacoes n.d.a) clinical resources, public clinical gait videos from GAVD (Ranjan et al. 2025), functional adult videos from Health&Gait (Zafra-Palma et al. 2025), multi-site Parkinsonian meshes from CARE-PD (Adeli et al. 2025), and depression-risk visual gait sequences from D-Gait (Liu et al. 2024). In this paper, wearable records enter the model as IMU time series, while video, silhouette, skeleton, and mesh resources are converted into multi-view gait sequences. The target is a public-source abnormal-gait screening protocol rather than a disease-diagnostic endpoint. The sources still differ in population, acquisition protocol, label vocabulary, and preprocessing pipeline, so pooled training must account for source-specific support and label structure.



A pooled binary classifier can exploit these differences, for example by associating a screen-negative reference repository or a disease-specific wearable protocol with the label. This is a familiar shortcut-learning failure mode (Geirhos et al. 2020; DeGrave, Janizek, and Lee 2021; Ong Ly et al. 2024). Source suppression is a natural response to this failure mode because it attempts to reduce the amount of source information carried by the representation. The difficulty is that suppression itself requires evidence: a model can learn to remove source-specific nuisance variation only when multiple sources instantiate the same label-modality condition.

In a label-modality-acquisition stratum represented by a single source, a conditional source critic lacks the cross-source variation needed to separate removable provenance from disease-relevant movement evidence. An unqualified source-suppression objective can then penalize the very movement pattern that identifies pathology. SourceGuard-Gait uses this support-admissibility constraint as its organizing principle. The support matrix determines which strata receive source-oriented regularization, which strata are reported as support gaps, and how each robustness claim is interpreted.

These observations lead to the central idea of the paper. Heterogeneous gait learning requires a support-aware robustness contract: every source-suppression operation should state where it is support-admissible, how unsupported strata remain usable for screening, and how residual source information is audited. SourceGuard-Gait implements this contract as claim-bounded invariance: source-oriented losses are activated only where the support matrix shows an empirical cross-source contrast, and the learned embedding is audited for residual source information. The paper makes three focused contributions.

First, it formulates heterogeneous public gait learning as a support-aware screening problem and gives a concise support-admissibility criterion for source suppression. The formulation separates movement evidence used for prediction from source, modality, subject, acquisition, and condition-family variables used for splitting, routing, reporting, and residual-source evaluation.

Second, it introduces SourceGuard-Gait as a claim-