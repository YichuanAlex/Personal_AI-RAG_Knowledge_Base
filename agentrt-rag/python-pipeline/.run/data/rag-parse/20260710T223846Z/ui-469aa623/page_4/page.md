## SourceGuard-Gait

SourceGuard-Gait operationalizes the formulation above as a support-gated representation-learning framework. Its pipeline is: metadata-filtered movement parsing, subject-disjoint splitting, training-split support-matrix construction, support-gated training, modality-specific encoding, shared screening embedding, and residual-source evaluation. The design keeps source information available for routing, regularization, stratified evaluation, and source-probe testing while screening prediction is made from movement embeddings.

## Overview

Using the variables defined in the problem formulation, SourceGuard-Gait maps each admitted movement sample into a shared embedding  $ z_i \in \mathbb{R}^d $, with  $ d = 256 $:

 $$ z_{i}=F_{\theta}(G_{m_{i}}(x_{i})), $$ 

 $$ \hat{p}_{i}=\sigma(w^{\top}z_{i}+b). $$ 

Here  $ G_{m_i} $ is the encoder selected by modality,  $ F_\theta $ is a lightweight residual projection into the shared space, and  $ w^\top z_i + b $ is a scalar binary screening head. The support gate controls which source-based losses and claims are active for the stratum containing sample i.

## Metadata-Filtered Movement Interface

The metadata-filtered interface controls the transition from raw public records to model inputs. Multi-view sequence inputs include rendered meshes, silhouettes, GEIs, SEIs, pose templates, or frame sequences normalized to  $ 64 \times 64 $. IMU inputs include numeric sensor trajectories after removing high-risk administrative or clinical fields. Source identifiers, subject identifiers, file paths, clinical text, demographic descriptors, event markers, contact indicators, and time-like columns are retained for grouping or source-probe evaluation when needed and excluded from screening prediction. This filtering reduces direct metadata leakage, but visual artifacts from cameras, crops, or extractors may remain and are therefore audited through source probes. Equivalently, the raw record is deterministically mapped to admitted movement fields, while variables that may identify source, subject, collection protocol, or clinical annotation are blocked from the predictor.

## Support Matrix and Support-Gated Routing

The support matrix is the core routing object in SourceGuard-Gait. It is computed after the subject-disjoint split and before model fitting, using only training records. If  $ q(m, y) = 1 $, examples in that modality-label stratum have a cross-source comparison basis, and source regularization and source alignment are allowed. If  $ q(m, y) = 0 $, the screening loss still uses the example, but source suppression terms are skipped for that stratum and the result is reported as a support gap.

For a mini-batch $B$, let $q_i = q(m_i, y_i)$ and $\bar{B}^+ = \{i \in B : q_i = 1\}$. Source-oriented losses are evaluated on $B^+$. Screening and metric-learning losses are evaluated on the full movement batch. This routing rule turns the support matrix into a gate over the learning objective and preserves

Stratum Sources with $n \geq \tau$ $q$ Src. loss Claim

IMU-neg. WearGait-PD: 572 0 off support gap
IMU-pos. WearGait-PD: 712 0 off support gap
MV-neg. CASIA-B: 4520; 1 on comparable Health&Gait: 1068; Hemiplegic: 60; GAIT-IT/IST: 88; GAVD: 393; CARE-PD: 708; D-Gait: 12282

MV-pos. Hemiplegic: 62; GAIT-IT/IST: 173; GAVD: 871; CARE-PD: 1705; D-Gait: 6640

on comparable

Table 1: Support-gated routing under  $ \tau = 50 $. Source suppression and MMD alignment are enabled only in comparable strata; all strata remain available for screening learning and reporting.

unsupported samples for screening learning and support-gap reporting.

The same support view also shapes mini-batch construction. Let  $ g = (s, y) $ be a nonempty source-label group in the training split. Each batch samples eight groups uniformly from the nonempty group set and then samples four instances with replacement inside each selected group. Thus every represented group contributes the same per-batch cap, including support-gap strata, while large screen-negative sequence corpora cannot dominate the gradient before smaller clinical strata are seen.

## Modality Encoders

The architectural novelty lies in support-aware routing and residual-source testing; the encoders instantiate that framework for multi-view sequence and wearable gait inputs.

The multi-view branch follows set-based gait recognition practice (Chao et al. 2019): frames, GEI/SEI templates, pose templates, and rendered views are normalized to  $ 64 \times 64 $, lifted by convolutional stages, aggregated over time, and pooled over horizontal body regions. Learned feature stages use 32, 64, and 128 channels after the input image has been lifted from the spatial grid; these are feature channels, not input dimensions. The wearable branch treats each record as a multichannel time series, removes metadata and event columns, standardizes each channel within sequence, clips standardized values to  $ [-5, 5] $, and encodes short- and long-range motion with temporal convolutions, a bidirectional recurrent layer, and attention. Both branches output a 256-dimensional vector.

## Shared Embedding and Screening Head

The shared projection receives whichever modality is present for a sample. When a mini-batch contains both multi-view sequence and IMU examples, their encoded vectors are represented as separate batch elements in the common embedding space. The projection is residual:

 $$ z_{i}=e_{i}+R_{\theta}(e_{i}), $$ 

where  $ e_{i} $ is the modality-specific embedding and  $ R_{\theta} $ is a two-layer MLP with LayerNorm, ReLU, and dropout. A linear head maps  $ z_{i} $ to the screen-positive probability.