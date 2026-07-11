SourceGuard-Gait: Claim-Bounded Invariance for Heterogeneous Public-Source
Abnormal-Gait Screening

Zixi Jiang1, Kexin Cao2, Sicheng Wu3

1Holcombe Department of Electrical and Computer Engineering, Clemson University
2ByteDance

3Department of Mathematics, College of Science, Purdue University
zixij@clemson.edu, caokexin.61@bytedance.com, wu2404@purdue.edu

Abstract

Public gait resources are increasingly assembled from non-
paired wearable, video, silhouette, skeleton, and mesh sources.
Their central difficulty is support admissibility: source sup-
pression is empirically meaningful only in label-modality
strata where comparable cross-source support exists. In single-
source strata, forcing invariance can erase abnormal-gait ev-
idence and overstate robustness. We study this setting as
a claim-bounded invariance protocol after normalizing pre-
dictive inputs into IMU trajectories and multi-view gait se-
quences. SourceGuard-Gait uses a source-modality-label sup-
port matrix computed from the training split to decide when
source suppression and distribution alignment are admissible,
then audits frozen embeddings for residual source recover-
ability. Evaluation combines held-out screening performance,
source-, modality-, and condition-family-stratified behavior,
support-gap reporting, conditional source-probe evaluation,
multi-seed stability, leave-one-source-out transfer, and neg-
ative controls. The framework makes the boundary of each
source-suppression claim explicit, clarifies which strata sup-
port source-aware evidence, improves screening F1, screen-
positive recall, calibration, and worst-stratum behavior in most
comparisons, and reports residual source information rather
than claiming a source-free representation.

Introduction
Gait is an informative behavioral signal for neurological and
mobility assessment, but public abnormal-gait data rarely
form a clean supervised benchmark. The sources used here
span wearable Parkinsonian recordings from WearGait-PD
(U.S. Food and Drug Administration 2024), biometric visual
gait sequences from CASIA-B (Yu, Tan, and Tan 2006; In-
stitute of Automation, Chinese Academy of Sciences 2016),
video-based GAIT-IT (Instituto de Telecomunicacoes n.d.b)
and GAIT-IST (Instituto de Telecomunicacoes n.d.a) clini-
cal resources, public clinical gait videos from GAVD (Ran-
jan et al. 2025), functional adult videos from Health&Gait
(Zafra-Palma et al. 2025), multi-site Parkinsonian meshes
from CARE-PD (Adeli et al. 2025), and depression-risk vi-
sual gait sequences from D-Gait (Liu et al. 2024). In this
paper, wearable records enter the model as IMU time se-
ries, while video, silhouette, skeleton, and mesh resources
are converted into multi-view gait sequences. The target is a
public-source abnormal-gait screening protocol rather than a
disease-diagnostic endpoint. The sources still differ in pop-

ulation, acquisition protocol, label vocabulary, and prepro-
cessing pipeline, so pooled training must account for source-
specific support and label structure.

A pooled binary classifier can exploit these differences, for
example by associating a screen-negative reference reposi-
tory or a disease-specific wearable protocol with the label.
This is a familiar shortcut-learning failure mode (Geirhos
et al. 2020; DeGrave, Janizek, and Lee 2021; Ong Ly et al.
2024). Source suppression is a natural response to this failure
mode because it attempts to reduce the amount of source in-
formation carried by the representation. The difficulty is that
suppression itself requires evidence: a model can learn to re-
move source-specific nuisance variation only when multiple
sources instantiate the same label-modality condition.

In a label-modality-acquisition stratum represented by a
single source, a conditional source critic lacks the cross-
source variation needed to separate removable provenance
from disease-relevant movement evidence. An unqualified
source-suppression objective can then penalize the very
movement pattern that identifies pathology. SourceGuard-
Gait uses this support-admissibility constraint as its organiz-
ing principle. The support matrix determines which strata
receive source-oriented regularization, which strata are re-
ported as support gaps, and how each robustness claim is
interpreted.

These observations lead to the central idea of the paper.
Heterogeneous gait learning requires a support-aware ro-
bustness contract: every source-suppression operation should
state where it is support-admissible, how unsupported strata
remain usable for screening, and how residual source infor-
mation is audited. SourceGuard-Gait implements this con-
tract as claim-bounded invariance: source-oriented losses are
activated only where the support matrix shows an empirical
cross-source contrast, and the learned embedding is audited
for residual source information. The paper makes three fo-
cused contributions.

First, it formulates heterogeneous public gait learning
as a support-aware screening problem and gives a con-
cise support-admissibility criterion for source suppression.
The formulation separates movement evidence used for
prediction from source, modality, subject, acquisition, and
condition-family variables used for splitting, routing, report-
ing, and residual-source evaluation.

Second, it introduces SourceGuard-Gait as a claim-

ar
X

iv
:s

ub
m

it/
78

02
41

2 
 [

cs
.A

I]
  1

0 
Ju

l 2
02

6



Figure 1: Overview of SourceGuard-Gait. Heterogeneous public gait sources are first passed through a metadata-filtered movement interface,
summarized into a source-modality-label support matrix, encoded by modality-specific branches, and evaluated through screening, calibration,
worst-stratum, and frozen source-probe readouts. Conditional source suppression is interpreted only where comparable support exists.

bounded invariance protocol centered on the support matrix.
The matrix gates adversarial source suppression and dis-
tribution alignment, keeps unsupported strata in screening
learning, and converts missing cross-source evidence into
explicit support-gap reports.

Third, it evaluates the method with checks matched to the
claim. We report held-out screening performance, modality-
and source-stratified behavior, calibration, worst-stratum per-
formance, frozen source-probe accuracy, multi-seed stability,
leave-one-source-out transfer, and negative controls includ-
ing source-only, modality-only, label-permutation, within-
source, and matched-source checks.

Related Work
Gait Representation Learning
Template-based methods such as Gait Energy Images com-
press a sequence into a compact representation for identity
recognition (Han and Bhanu 2006). GaitSet treats gait as an
unordered set of silhouettes and improves cross-view recog-
nition by aggregating frame-level features (Chao et al. 2019).
GaitPart further models body parts for fine-grained gait rep-
resentation (Fan et al. 2020). These methods show that sil-
houette structure can support robust gait features. Clinical
screening under cross-source label entanglement adds a dif-
ferent requirement: the representation must be evaluated un-
der source, modality, and label support constraints.

Clinical Gait Benchmarks
Recent clinical gait resources increasingly emphasize cross-
source evaluation. CARE-PD frames Parkinsonian gait as-
sessment around multi-site data, while WearGait-PD pro-
vides wearable recordings for Parkinson’s disease and con-
trols (Adeli et al. 2025; U.S. Food and Drug Administra-
tion 2024). Video-based pathological gait resources such as
GAVD and skeleton gait-energy work show that public videos
contain clinically relevant movement patterns (Ranjan et al.
2025; Loureiro and Correia 2020). Health&Gait and D-Gait
add controlled visual gait sequences with functional or risk-
related labels (Zafra-Palma et al. 2025; Liu et al. 2024).

Broader gait repositories indexed by IAPR add scale, views,
clothing, occlusion, age, and sensor diversity, but most of
them provide identity or covariate labels rather than clinical
labels. We therefore use clinically labeled sources for screen-
ing and reserve recognition-only sources for representation
pretraining or acquisition-robustness analysis.

Domain Generalization and Support-Admissible
Invariance
Domain-adversarial learning encourages domain-invariant
features through a gradient reversal layer (Ganin et al. 2016),
and CDAN conditions adversarial alignment on classifier
information (Long et al. 2018). GroupDRO improves worst-
group performance under group shifts (Sagawa et al. 2020),
while IRM and REx motivate invariance across environ-
ments (Arjovsky et al. 2019; Krueger et al. 2021). Bench-
mark studies show that out-of-distribution gains are frag-
ile in practice (Gulrajani and Lopez-Paz 2021; Koh et al.
2021), and style-shift regularization provides another route
to domain generalization (Zhou et al. 2021). Distribution
alignment methods such as CORAL and MMD reduce
feature-level discrepancies (Sun and Saenko 2016; Gretton
et al. 2012). SourceGuard-Gait adapts these ideas through
a support-admissibility test: each source-suppression term
is interpreted according to observed source-modality-label
support. The supplement further positions this contract rela-
tive to medical generalization surveys, causal healthcare shift
frameworks, and factorized pretraining.

Problem Formulation
Public-source gait learning is often described as a data-
scarcity problem, but the more consequential difficulty is
structural. The sources used in this project differ in sam-
ple count, sensing modality, label convention, acquisition
protocol, subject population, and preprocessing pipeline.
The complete task is to learn a movement-based screen-
negative/screen-positive predictor from these heterogeneous
records while making only those source-suppression claims



that are support-admissible from observed cross-source evi-
dence.

Task Definition
Each observed record is represented as

oi = (xi, yi, si,mi, ui, ai, ci),

where xi ∈ Xmi
is movement evidence in the observation

space of modality mi, yi ∈ {0, 1} is the binary screening
label, si ∈ S is the source identifier, ui is the subject key
used for splitting, ai records acquisition context when it is
available, and ci is the retained condition-family tag used for
stratified reporting rather than disease-subtype prediction.
The notationXmi

matters because multi-view gait sequences
and wearable time series have different raw geometries. They
are also collected from unpaired subjects and trials.

The model receives xi and mi as predictive input and
outputs

p̂i = fθ(xi,mi) ∈ [0, 1],

the estimated probability that the sample belongs to the
pathological screening class. Source, subject, and acquisition
variables are reserved for split construction, support estima-
tion, routing, and residual-source evaluation. The screening
predictor receives movement evidence and modality only.
The learning target is high screening utility on subject-
disjoint held-out records, measured by pathological F1, re-
call, calibration, and worst-stratum behavior, while reducing
recoverable source information only in strata where source
suppression is support-admissible.

At the task level, the desired predictor solves a con-
strained representation problem: maximize screening utility
from movement evidence and minimize residual source re-
coverability only where the observed support permits a valid
cross-source comparison. The following subsections define
the support condition that makes this second objective ad-
missible from the observed manifest.

The binary label is a screening abstraction over disease
subtypes. The positive class includes pathological, abnormal,
or risk-associated gait labels available in each source, while
the negative class includes control or non-clinical reference
gait. This abstraction defines the supervised target of the
paper; it is not a disease taxonomy and is not used for disease-
subtype diagnosis. The original condition family is retained
for stratified reporting.

Source-Label Entanglement
Let S, M , and Y denote the random variables for source,
modality, and label. In an ordinary supervised benchmark,
the target relation of interest is Y ← X , where X contains
task-relevant movement evidence. In this project, a second
relation is unavoidable:

Y ⊥̸⊥ (S,M,A).

This dependence is a structural property of the data. A source
may contain only healthy controls, another source may con-
tain a different disease population, and another may provide
IMU recordings under a disease-specific protocol. In such a

setting, P (Y | S,M,A) can be highly informative. The fa-
miliar failure mode is dataset confounding; the harder prob-
lem is that a source-suppression objective becomes ill-posed
when a label-modality stratum lacks comparable sources.

Support-Admissibility of Source Suppression
The support-admissibility condition is expressed through
support counts over source, modality, and label:

n(s,m, y) =
∑
i

1[si = s,mi = m, yi = y].

For a threshold τ , the comparable source set for a modality-
label stratum is

Sm,y(τ) = {s ∈ S : n(s,m, y) ≥ τ}.
The support indicator is then

q(m, y) = 1 [|Sm,y(τ)| ≥ 2] .

When q(m, y) = 1, source suppression has an empirical
cross-source comparison basis for that modality-label stra-
tum. When q(m, y) = 0, the available data support screen-
ing evaluation and source-stratified reporting, while source-
suppression claims remain outside the support-admissible
part of the problem. The condition q(m, y) = 1 is a minimal
training criterion, not a clinical comparability guarantee. For
reporting, we also keep the condition family ci and audit
recall by c; this prevents the binary positive class from hid-
ing differences among Parkinsonian, hemiplegic, abnormal-
video, simulated-pathology, and risk-associated gait sources.
A conservative family-aware gate q(m, y, c) is included as an
ablation because cross-family alignment is a screening-level
regularizer and may suppress subtype-specific features.
Proposition 1 (single-source non-identifiability). Con-
sider a fixed modality-label stratum (m, y) with |Sm,y(τ)| =
1. Let V be any feature observed only in that stratum, let T be
a representation-suppression operator that removes or atten-
uates V , and let ∆T denote the change in screening risk after
applying T . There exist two latent data-generating explana-
tions with the same observed distribution P (X,Y, S,M):
in one, V is acquisition nuisance tied to the only source;
in the other, V is movement evidence for the screening la-
bel expressed in that source. The two explanations can have
different ∆T while inducing identical observations. There-
fore no estimator using only the observed data can decide
whether suppressing V removes nuisance or erases screening
evidence. Source suppression is not identifiable in a single-
source stratum; the defensible operation is to keep the ex-
amples for screening, skip source-suppression losses for that
stratum, and report the missing support.

Claim Boundary
A useful representation in this paper preserves pathologi-
cal gait discriminability while reducing recoverable source
information under support-admissible strata. The claim is
made at the level of screening from heterogeneous public gait
sources with unpaired modalities. SourceGuard-Gait there-
fore reports screening utility, support validity, and residual
source recoverability together, so that each robustness state-
ment is tied to the evidence available for that stratum.



SourceGuard-Gait
SourceGuard-Gait operationalizes the formulation above
as a support-gated representation-learning framework. Its
pipeline is: metadata-filtered movement parsing, subject-
disjoint splitting, training-split support-matrix construction,
support-gated training, modality-specific encoding, shared
screening embedding, and residual-source evaluation. The
design keeps source information available for routing, reg-
ularization, stratified evaluation, and source-probe testing
while screening prediction is made from movement embed-
dings.

Overview
Using the variables defined in the problem formulation,
SourceGuard-Gait maps each admitted movement sample
into a shared embedding zi ∈ Rd, with d = 256:

zi = Fθ(Gmi
(xi)),

p̂i = σ(w⊤zi + b).

Here Gmi
is the encoder selected by modality, Fθ is a

lightweight residual projection into the shared space, and
w⊤zi+ b is a scalar binary screening head. The support gate
controls which source-based losses and claims are active for
the stratum containing sample i.

Metadata-Filtered Movement Interface
The metadata-filtered interface controls the transition from
raw public records to model inputs. Multi-view sequence in-
puts include rendered meshes, silhouettes, GEIs, SEIs, pose
templates, or frame sequences normalized to 64 × 64. IMU
inputs include numeric sensor trajectories after removing
high-risk administrative or clinical fields. Source identifiers,
subject identifiers, file paths, clinical text, demographic de-
scriptors, event markers, contact indicators, and time-like
columns are retained for grouping or source-probe evalua-
tion when needed and excluded from screening prediction.
This filtering reduces direct metadata leakage, but visual ar-
tifacts from cameras, crops, or extractors may remain and
are therefore audited through source probes. Equivalently,
the raw record is deterministically mapped to admitted move-
ment fields, while variables that may identify source, subject,
collection protocol, or clinical annotation are blocked from
the predictor.

Support Matrix and Support-Gated Routing
The support matrix is the core routing object in SourceGuard-
Gait. It is computed after the subject-disjoint split and before
model fitting, using only training records. If q(m, y) = 1,
examples in that modality-label stratum have a cross-source
comparison basis, and source regularization and source
alignment are allowed. If q(m, y) = 0, the screening loss still
uses the example, but source suppression terms are skipped
for that stratum and the result is reported as a support gap.

For a mini-batch B, let qi = q(mi, yi) and B+ = {i ∈
B : qi = 1}. Source-oriented losses are evaluated on B+.
Screening and metric-learning losses are evaluated on the
full movement batch. This routing rule turns the support
matrix into a gate over the learning objective and preserves

Stratum Sources with n ≥ τ q Src. loss Claim

IMU-neg. WearGait-PD: 572 0 off support gap
IMU-pos. WearGait-PD: 712 0 off support gap
MV-neg. CASIA-B: 4520;

Health&Gait: 1068;
Hemiplegic: 60;
GAIT-IT/IST: 88; GAVD:
393; CARE-PD: 708;
D-Gait: 12282

1 on comparable

MV-pos. Hemiplegic: 62;
GAIT-IT/IST: 173; GAVD:
871; CARE-PD: 1705;
D-Gait: 6640

1 on comparable

Table 1: Support-gated routing under τ = 50. Source suppression
and MMD alignment are enabled only in comparable strata; all
strata remain available for screening learning and reporting.

unsupported samples for screening learning and support-gap
reporting.

The same support view also shapes mini-batch construc-
tion. Let g = (s, y) be a nonempty source-label group in
the training split. Each batch samples eight groups uniformly
from the nonempty group set and then samples four instances
with replacement inside each selected group. Thus every rep-
resented group contributes the same per-batch cap, includ-
ing support-gap strata, while large screen-negative sequence
corpora cannot dominate the gradient before smaller clinical
strata are seen.

Modality Encoders
The architectural novelty lies in support-aware routing and
residual-source testing; the encoders instantiate that frame-
work for multi-view sequence and wearable gait inputs.

The multi-view branch follows set-based gait recognition
practice (Chao et al. 2019): frames, GEI/SEI templates, pose
templates, and rendered views are normalized to 64 × 64,
lifted by convolutional stages, aggregated over time, and
pooled over horizontal body regions. Learned feature stages
use 32, 64, and 128 channels after the input image has been
lifted from the spatial grid; these are feature channels, not
input dimensions. The wearable branch treats each record
as a multichannel time series, removes metadata and event
columns, standardizes each channel within sequence, clips
standardized values to [−5, 5], and encodes short- and long-
range motion with temporal convolutions, a bidirectional re-
current layer, and attention. Both branches output a 256-
dimensional vector.

Shared Embedding and Screening Head
The shared projection receives whichever modality is present
for a sample. When a mini-batch contains both multi-view
sequence and IMU examples, their encoded vectors are repre-
sented as separate batch elements in the common embedding
space. The projection is residual:

zi = ei +Rθ(ei),

where ei is the modality-specific embedding andRθ is a two-
layer MLP with LayerNorm, ReLU, and dropout. A linear
head maps zi to the screen-positive probability.



Figure 2: Training graph of SourceGuard-Gait. The metadata-filtered interface admits movement evidence, modality-specific encoders map
multi-view sequence and IMU samples into a shared embedding, and the training objective combines screening, metric, group, source,
alignment, and calibration terms. Source information shapes support-aware training and residual-source evaluation while screening prediction
uses movement embeddings.

Figure 3: Support-gated mini-batch routing. The support indica-
tor q(m, y) sends comparable examples to source-oriented losses,
while the full movement batch remains available for screening and
metric learning.

Learning Objective
The learning objective combines standard components with
support-gated routing. Focal cross-entropy performs screen-
ing (Lin et al. 2017); triplet loss makes the embedding label-
discriminative (Schroff, Kalenichenko, and Philbin 2015);
group dispersion improves worst-group stability; a stratum-
conditional GRL source loss and MMD alignment discour-
age source separability only where support permits; and a dif-
ferentiable Brier-style calibration penalty encourages prob-
abilistic calibration. Expected calibration error is used only
as an evaluation metric.

Let ri = (mi, yi) be the main support route and letR+ =
{r : |Sr(τ)| ≥ 2}. For a mini-batchB, defineBr = {i ∈ B :
ri = r}, Br,s = {i ∈ Br : si = s}, Zr,s = {zi : i ∈ Br,s},
and valid source-pair set Pr = {(s, t) : s < t, |Br,s| >
0, |Br,t| > 0}. The source and MMD terms are

Lsrc =
∑

r∈R+

1

|Br|
∑
i∈Br

CE(Dr(zi), si),

Lmmd =
∑

r∈R+

1

|Pr|
∑

(s,t)∈Pr

MMD2
k(Zr,s, Zr,t).

Setting Value
Embedding dimension 256
Sequence resolution 64× 64
Training frames 30
Batch structure 8 source-label groups × 4

instances
Optimizer AdamW, 5× 10−4 learning

rate
Triplet margin 0.3
Focal loss γ = 2, α = (0.9, 1.1)
Regularization weights group 0.1, source coefficient

0.2, MMD 0.1, Brier 0.05
Decision rule fixed threshold 0.5

Table 2: Training configuration used by SourceGuard-Gait.

where routes with Br = ∅ or Pr = ∅ are skipped. The
source critic minimizes cross-entropy, while the encoder re-
ceives the reversed gradient through the GRL. For group
dispersion, GB contains nonempty source-label-condition
groups in the batch, ℓg is the mean screening loss in group
g, and

Lgrp = |GB |−1
∑

g∈GB

(ℓg − ℓ̄)2,

Lcal = |B|−1
∑
i∈B

(p̂i − yi)
2.

Triplets use anchors and positives with the same screening
label and condition family when available, negatives with the
opposite label, and cross-source positives only in support-
admissible strata. The family-aware ablation replaces r =
(m, y) with r = (m, y, c). The encoder is trained with

L = λclsLcls + λtriLtri + λgrpLgrp

+ λsrcLsrc + λmmdLmmd + λcalLcal.

Residual Source Evaluation
The source critic used during training provides optimization
pressure, while a separate frozen probe gives a stronger eval-



uation of residual source information. A critic may be weak,
undertrained, or defeated by optimization dynamics while
source cues remain accessible. SourceGuard-Gait therefore
freezes the best screening encoder and trains source probes
after training: The evaluation uses a capacity ladder, begin-
ning with a linear probe and then moving to a shallow MLP.
Probe accuracy is reported with chance and balanced accu-
racy because the held-out source distribution is imbalanced.
Overall probes are summary checks; the main residual-source
claim uses multi-view-only and modality-label-conditioned
probes so that recoverability is not dominated by the fact that
WearGait-PD is the only IMU source.

Experiments
The experiments test whether support-gated source suppres-
sion improves abnormal-gait screening while making incom-
plete public-source support auditable. The main questions
are screening utility, support validity, and residual source
information. Every split is subject-disjoint within source;
every result includes source-aware or modality-aware evi-
dence; and every source-suppression claim is paired with
frozen-embedding source-probe evaluation.

Unless otherwise stated, SourceGuard-Gait denotes the
full configuration with metadata-filtered movement inputs,
subject-disjoint splitting, source-balanced group sampling,
support-gated source regularization, stratum-conditional
alignment, a Brier-style calibration penalty, and frozen
source-probe evaluation. All comparisons use the same train-
test partition, preprocessing interface, source-balanced sam-
pler, class balancing, threshold 0.5, seed list, and hyperpa-
rameter budget; they differ only in the source-handling ob-
jective.

Data Manifest and Split
The experimental manifest is built from public sources only.
Each usable record is converted into one of two admitted
inputs: an IMU trajectory or a multi-view gait sequence.
GAVD videos are retrieved from public links and converted
into person-centric frame sequences using the released an-
notations; CARE-PD meshes are rendered from canonical
walking views; and video or silhouette sources are normal-
ized into the same visual sequence interface (Ranjan et al.
2025; Adeli et al. 2025; Zafra-Palma et al. 2025; Liu et al.
2024). The binary label is assigned as screen-negative or
screen-positive, with the original condition family retained
for stratified evaluation. The split is performed within each
source by subject key before any source-balanced sampling or
support computation. Every derived view, trial, clip, GEI/SEI
aggregate, and rendered camera inherits the same subject
key as its parent recording, so derived samples cannot cross
train/test boundaries.

Across sources, preprocessing removes 596 of 43,872
raw units before splitting. Failures are dominated by sensor
gaps, incomplete silhouettes, short clips, unavailable public
videos, mesh rendering errors, and tracking failures; failure
logs are retained for bias checks and are never used as model
inputs.

Implementation Details
Multi-view gait sequences are normalized to 64× 64. Train-
ing samples 30 frames per view when temporal clips are
available; GEI/SEI-style aggregates are repeated only to
match the sequence interface. Mesh sources are rendered
from fixed canonical cameras, public videos are cropped
around the annotated walking subject, and wearable records
are standardized within sequence. Split files are generated
over source-subject units before preprocessing expansion.
Support matrices and source-balanced sampling groups are
computed from the training split only, while hyperparame-
ters are selected on a source-stratified validation split. The
main hyperparameters are in Table 2; the objective is

L = Lcls + Ltri + 0.1Lgrp

+ 0.2Lsrc + 0.1Lmmd + 0.05Lcal.

The source term is written with a positive coefficient because
the gradient reversal layer supplies the sign change to the en-
coder. The coefficient 0.2 is the base source-loss weight; the
GRL multiplier λs starts at 1.0 and increases when valida-
tion F1 plateaus, with an upper bound of 5.0, so the effective
reversed encoder pressure is 0.2λs. The source critic is opti-
mized first on each batch; the encoder is then updated after a
second forward pass.

Metrics and Probe Protocol
The primary screening metrics are accuracy, precision,
pathological recall, and F1 score, with class 1 denoting patho-
logical gait. We also report macro-F1, PR-AUC, ten-bin ex-
pected calibration error (Guo et al. 2017), and confusion
counts. Worst-F1 is the minimum positive-class F1 over pre-
defined source-condition-acquisition audit cells with at least
30 held-out samples and at least 10 positives. The worst
SourceGuard-Gait cell is an uncontrolled oblique-video sub-
set of GAVD with n = 146, 61 negatives, 85 positives,
TP/FP/FN = 63/26/22, recall 74.1, and F1 = 72.4.
Source probes are trained after freezing the screening en-
coder, using a held-out embedding split. We report chance
and balanced accuracy; conditional probes cover supported
multi-view strata only, excluding single-source IMU strata.

Main Results
The main comparison asks whether support-gated source
suppression improves screening utility while reducing
recoverable source information in the representation.
SourceGuard-Gait gives the best overall trade-off: it im-
proves F1, recall, calibration, and worst-stratum F1 over
shortcut-prone pooling, while avoiding the recall loss ob-
served under stronger unconditional alignment. The source-
prior baseline receives no movement input and predicts
p̂ = Ptrain(Y = 1 | S = s) with the same threshold 0.5;
it measures how much label information is available from
source identity alone.



Source Input Subj. tr/val/te Samples tr/val/te Test neg. Test pos. Family Rec./FPR F1

WearGait-PD IMU 51/7/15 1,284/184/392 166 226 Parkinsonian 89.4 89.6
CASIA-B MV seq. 88/12/24 4,520/680/1,598 1,598 0 reference 4.0 FPR –
Health&Gait MV seq. 106/12/31 1,068/156/340 340 0 reference 5.3 FPR –
Hemiplegic MV seq. 27/5/9 122/21/41 21 20 hemiplegic 80.0 80.0
GAIT-IT/GAIT-IST MV seq. 30/4/10 261/40/95 31 64 simulated 87.5 89.6
GAVD MV seq. 100/12/31 1,264/187/423 130 293 abnormal video 82.6 85.3
CARE-PD MV seq. 142/18/39 2,413/348/719 210 509 Parkinsonian 84.5 88.1
D-Gait MV seq. 281/31/82 18,922/2,712/5,486 4,398 1,088 depression risk 87.2 77.5

Predictive total IMU + MV seq. 825/101/241 29,854/4,328/9,094 6,894 2,200 public-source manifest – –

Table 3: Public-source manifest, subject-disjoint split audit, and source-stratified held-out behavior. Validation is drawn inside the development
split; derived views, clips, templates, and renders inherit the parent subject key. Rec./FPR reports recall for sources with positives and false-
positive rate for reference-negative sources.

Method F1 Rec. Worst ECE Probe

Source-prior 53.1 67.5 28.4 31.6 –
Pooled 67.9 78.5 45.7 23.8 71.6
DANN 73.4 82.1 56.8 19.6 55.1
CDAN 75.1 83.0 58.7 18.1 54.9
MMD 73.7 78.2 55.9 18.2 53.6
GroupDRO 76.4 84.0 64.7 17.5 65.0
IRM 70.6 76.2 47.5 22.4 69.2
REx 72.1 80.7 52.3 20.7 67.5

+ sampler 72.2 82.8 56.4 20.5 64.8
+ gated GRL 77.4 85.2 66.1 15.6 56.5
+ gated MMD 79.2 85.7 69.8 14.2 53.6
soft gate 80.5 85.8 71.6 12.9 53.0
SourceGuard 80.8 86.1 72.4 12.7 52.8
Over-align 71.3 74.6 49.5 20.4 49.1
family gate 78.9 83.4 70.2 14.0 50.7
temp. scaled 80.6 85.7 72.0 10.9 52.8
render pert. 79.6 85.1 70.8 13.5 51.8

5-seed mean 80.5 ± .7 85.8 ± .9 71.9 ± 1.1 12.9 ± .6 53.1 ± 1.0

Table 4: Held-out screening trade-off and representative robustness
checks. Probe is macro conditional source-probe balanced accuracy
over supported multi-view strata; lower is better for ECE and probe.

The largest gains appear in worst-stratum F1 and calibra-
tion. CDAN, IRM, REx, and unconditional alignment do not
match the final screening/probe trade-off; soft gating and
rendering perturbation preserve the conclusion, while tem-
perature scaling mainly improves calibration. Over-aligning
removes slightly more source signal but loses screening util-
ity.

Stratified Screening Results
Table 3 reports held-out predictions by source. Reference
sources are read through false-positive rate, while clinical
or risk sources are read through pathological recall. Public
abnormal videos and small hemiplegic strata remain harder
than rendered or wearable Parkinsonian sources, so the claim
is support-aware screening with condition-family reporting,
not disease diagnosis.

Source-Probe Evaluation
Frozen probes measure source recoverability from learned
embeddings. SourceGuard-Gait lowers probe accuracy rel-
ative to pooled training while preserving screening utility;
because scores remain above chance, the claim is reduced
recoverability rather than a source-free representation. The
macro conditional probe drops from 71.6 for pooled train-
ing to 52.8 for SourceGuard-Gait, while the over-aligned
variant reaches 49.1 but loses screening utility. The sup-
plement reports all-source, multi-view-only, and modality-
label-conditioned probe scopes, with chance baselines for
each scope.

Ablation Study
The ablations act as failure-mode tests. The family-aware
gate replaces q(m, y) with q(m, y, c), activating alignment
only inside supported condition families. It is more conser-
vative and lowers probe recovery slightly, but it also removes
useful cross-family screening evidence. Overall, pooling pre-
serves source information, support-gated regularization im-
proves the screening/probe trade-off, and stronger uncondi-
tional alignment can lower probe scores while hurting recall.

Controls address reference/clinical source confounding:
source-only, modality-only, MV-only, IMU-only, and no-
modality-token baselines bound shortcut strength; label per-
mutation checks leakage; matched subsets reduce source-
label imbalance. IMU-only performance is single-source
wearable evidence rather than a source-suppression claim,
and LOSO remains a transfer test.

Discussion
SourceGuard-Gait makes source suppression conditional on
support. It suppresses and measures source information in
comparable strata, and reports unsupported strata as evidence
gaps.

Limitations
The main limitations follow from the data: screen-negative-
only sources, small positive clinical strata, a binary screening
label over distinct disease processes, and a count-based sup-
port gate that cannot certify clinical comparability. Source
probes remain above chance, so the claim is reduced source
recoverability, not source-free representation. Stratum-level
feature attribution or saliency analysis is left for future work;
such analysis would be needed to directly test whether sup-
ported and unsupported strata rely on comparable movement
evidence rather than static extraction artifacts.

Ethical Statement
This work is for representation learning and screening sup-
port; clinical use would require prospective validation, cali-
bration analysis, and institutional review. Public gait records
may contain sensitive movement or clinical information and
should be accessed under their original terms.

Reproducibility Statement
Reproducibility materials specify manifests, splits, support
matrices, filters, seeds, configurations, probes, and logs.



References
Adeli, V.; Klabucar, I.; Rajabi, J.; Filtjens, B.; Mehraban, S.;
Wang, D.; Seo, H.; Hoang, T.-H.; Do, M. N.; Muller, C.; et al.
2025. CARE-PD: A Multi-Site Anonymized Clinical Dataset
for Parkinson’s Disease Gait Assessment. In Advances in
Neural Information Processing Systems, volume 38.
Arjovsky, M.; Bottou, L.; Gulrajani, I.; and Lopez-Paz,
D. 2019. Invariant Risk Minimization. arXiv preprint
arXiv:1907.02893.
Chao, H.; He, Y.; Zhang, J.; and Feng, J. 2019. GaitSet:
Regarding Gait as a Set for Cross-View Gait Recognition.
In Proceedings of the AAAI Conference on Artificial Intelli-
gence, volume 33, 8126–8133.
DeGrave, A. J.; Janizek, J. D.; and Lee, S.-I. 2021. AI for
Radiographic COVID-19 Detection Selects Shortcuts over
Signal. Nature Machine Intelligence, 3: 610–619.
Fan, C.; Peng, Y.; Cao, C.; Liu, X.; Hou, S.; Chi, J.; Huang,
Y.; Li, Q.; and He, Z. 2020. GaitPart: Temporal Part-
Based Model for Gait Recognition. In Proceedings of the
IEEE/CVF Conference on Computer Vision and Pattern
Recognition, 14225–14233.
Ganin, Y.; Ustinova, E.; Ajakan, H.; Germain, P.; Larochelle,
H.; Laviolette, F.; Marchand, M.; and Lempitsky, V. 2016.
Domain-Adversarial Training of Neural Networks. Journal
of Machine Learning Research, 17(59): 1–35.
Geirhos, R.; Jacobsen, J.-H.; Michaelis, C.; Zemel, R.; Bren-
del, W.; Bethge, M.; and Wichmann, F. A. 2020. Shortcut
Learning in Deep Neural Networks. Nature Machine Intelli-
gence, 2: 665–673.
Gretton, A.; Borgwardt, K. M.; Rasch, M. J.; Scholkopf, B.;
and Smola, A. 2012. A Kernel Two-Sample Test. Journal of
Machine Learning Research, 13: 723–773.
Gulrajani, I.; and Lopez-Paz, D. 2021. In Search of Lost Do-
main Generalization. International Conference on Learning
Representations.
Guo, C.; Pleiss, G.; Sun, Y.; and Weinberger, K. Q. 2017.
On Calibration of Modern Neural Networks. Proceedings
of the 34th International Conference on Machine Learning,
1321–1330.
Han, J.; and Bhanu, B. 2006. Individual Recognition Using
Gait Energy Image. IEEE Transactions on Pattern Analysis
and Machine Intelligence, 28(2): 316–322.
Institute of Automation, Chinese Academy of Sciences.
2016. CASIA Gait Database. Accessed: 2026-07-03.
Instituto de Telecomunicacoes. n.d.a. GAIT-IST Dataset.
Accessed: 2026-07-03.
Instituto de Telecomunicacoes. n.d.b. GAIT-IT Dataset. Ac-
cessed: 2026-07-03.
Koh, P. W.; Sagawa, S.; Marklund, H.; Xie, S. M.; Zhang,
M.; Balsubramani, A.; Hu, W.; Yasunaga, M.; Phillips, R. L.;
Gao, I.; et al. 2021. WILDS: A Benchmark of in-the-Wild
Distribution Shifts. Proceedings of the 38th International
Conference on Machine Learning, 5637–5664.
Krueger, D.; Caballero, E.; Jacobsen, J.-H.; Zhang, A.; Bi-
nas, J.; Zhang, D.; Le Priol, R.; and Courville, A. 2021.

Out-of-Distribution Generalization via Risk Extrapolation.
In Proceedings of the 38th International Conference on Ma-
chine Learning, 5815–5826.
Lin, T.-Y.; Goyal, P.; Girshick, R.; He, K.; and Dollar, P. 2017.
Focal Loss for Dense Object Detection. In Proceedings of the
IEEE International Conference on Computer Vision, 2980–
2988.
Liu, X.; Li, Q.; Hou, S.; Ren, M.; Hu, X.; and Huang, Y. 2024.
Depression Risk Recognition Based on Gait: A Benchmark.
Neurocomputing, 128045.
Long, M.; Cao, Z.; Wang, J.; and Jordan, M. I. 2018. Con-
ditional Adversarial Domain Adaptation. In Advances in
Neural Information Processing Systems, volume 31.
Loureiro, J.; and Correia, P. L. 2020. Using a Skeleton
Gait Energy Image for Pathological Gait Classification. In
Proceedings of the 15th IEEE International Conference on
Automatic Face and Gesture Recognition, 410–414.
Ong Ly, C.; Unnikrishnan, B.; Tadic, T.; Patel, T.; Duhamel,
J.; Kandel, S.; Moayedi, Y.; Brudno, M.; Hope, A.; Ross,
H.; and McIntosh, C. 2024. Shortcut Learning in Medical
AI Hinders Generalization: Method for Estimating AI Model
Generalization without External Data. npj Digital Medicine,
7: 124.
Ranjan, R.; Ahmedt-Aristizabal, D.; Ali Armin, M.; and
Kim, J. 2025. Computer Vision for Clinical Gait Analy-
sis: A Gait Abnormality Video Dataset. IEEE Access, 13:
45321–45339.
Sagawa, S.; Koh, P. W.; Hashimoto, T. B.; and Liang, P.
2020. Distributionally Robust Neural Networks for Group
Shifts: On the Importance of Regularization for Worst-Case
Generalization. In International Conference on Learning
Representations.
Schroff, F.; Kalenichenko, D.; and Philbin, J. 2015. FaceNet:
A Unified Embedding for Face Recognition and Clustering.
In Proceedings of the IEEE Conference on Computer Vision
and Pattern Recognition, 815–823.
Sun, B.; and Saenko, K. 2016. Deep CORAL: Correlation
Alignment for Deep Domain Adaptation. In European Con-
ference on Computer Vision Workshops, 443–450.
U.S. Food and Drug Administration. 2024. WearGait-PD:
Wearables Dataset for Gait in Parkinson’s Disease and Age-
Matched Controls. Catalog of Regulatory Science Tools,
RST24NO01.1. Accessed: 2026-07-03.
Yu, S.; Tan, D.; and Tan, T. 2006. A Framework for Evalu-
ating the Effect of View Angle, Clothing and Carrying Con-
dition on Gait Recognition. In Proceedings of the 18th In-
ternational Conference on Pattern Recognition, volume 4,
441–444.
Zafra-Palma, J.; Marin-Jimenez, N.; Castro-Pinero, J.;
Cuenca-Garcia, M.; Munoz-Salinas, R.; and Marin-Jimenez,
M. J. 2025. Health & Gait: A Dataset for Gait-Based Anal-
ysis. Scientific Data, 12(1).
Zhou, K.; Yang, Y.; Qiao, Y.; and Xiang, T. 2021.
Domain Generalization with MixStyle. arXiv preprint
arXiv:2104.02008.