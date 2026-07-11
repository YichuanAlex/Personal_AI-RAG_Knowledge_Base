that are support-admissible from observed cross-source evidence.

## Task Definition

Each observed record is represented as

 $$ o_{i}=\left(x_{i},y_{i},s_{i},m_{i},u_{i},a_{i},c_{i}\right), $$ 

where  $ x_i \in X_{m_i} $ is movement evidence in the observation space of modality  $ m_i $,  $ y_i \in \{0,1\} $ is the binary screening label,  $ s_i \in S $ is the source identifier,  $ u_i $ is the subject key used for splitting,  $ a_i $ records acquisition context when it is available, and  $ c_i $ is the retained condition-family tag used for stratified reporting rather than disease-subtype prediction. The notation  $ X_{m_i} $ matters because multi-view gait sequences and wearable time series have different raw geometries. They are also collected from unpaired subjects and trials.

The model receives $x_{i}$ and $m_{i}$ as predictive input and outputs

 $$ \hat{p}_{i}=f_{\theta}(x_{i},m_{i})\in[0,1], $$ 

the estimated probability that the sample belongs to the pathological screening class. Source, subject, and acquisition variables are reserved for split construction, support estimation, routing, and residual-source evaluation. The screening predictor receives movement evidence and modality only. The learning target is high screening utility on subject-disjoint held-out records, measured by pathological F1, recall, calibration, and worst-stratum behavior, while reducing recoverable source information only in strata where source suppression is support-admissible.

At the task level, the desired predictor solves a constrained representation problem: maximize screening utility from movement evidence and minimize residual source recoverability only where the observed support permits a valid cross-source comparison. The following subsections define the support condition that makes this second objective admissible from the observed manifest.

The binary label is a screening abstraction over disease subtypes. The positive class includes pathological, abnormal, or risk-associated gait labels available in each source, while the negative class includes control or non-clinical reference gait. This abstraction defines the supervised target of the paper; it is not a disease taxonomy and is not used for disease-subtype diagnosis. The original condition family is retained for stratified reporting.

## Source-Label Entanglement

Let S, M, and Y denote the random variables for source, modality, and label. In an ordinary supervised benchmark, the target relation of interest is  $ Y \leftarrow X $, where X contains task-relevant movement evidence. In this project, a second relation is unavoidable:

 $$ Y\not\perp\left(S,M,A\right). $$ 

This dependence is a structural property of the data. A source may contain only healthy controls, another source may contain a different disease population, and another may provide IMU recordings under a disease-specific protocol. In such a setting,  $ P(Y \mid S, M, A) $ can be highly informative. The familiar failure mode is dataset confounding; the harder problem is that a source-suppression objective becomes ill-posed when a label-modality stratum lacks comparable sources.



## Support-Admissibility of Source Suppression

The support-admissibility condition is expressed through support counts over source, modality, and label:

 $$ n(s,m,y)=\sum_{i}\mathbf{1}[s_{i}=s,m_{i}=m,y_{i}=y]. $$ 

For a threshold  $ \tau $, the comparable source set for a modality-label stratum is

 $$ \mathcal{S}_{m,y}(\tau)=\{s\in\mathcal{S}:n(s,m,y)\geq\tau\}. $$ 

 $$ q(m,y)=\mathbf{1}\left[\left|\mathcal{S}_{m,y}(\tau)\right|\geq2\right]. $$ 

When  $ q(m, y) = 1 $, source suppression has an empirical cross-source comparison basis for that modality-label stratum. When  $ q(m, y) = 0 $, the available data support screening evaluation and source-stratified reporting, while source-suppression claims remain outside the support-admissible part of the problem. The condition  $ q(m, y) = 1 $ is a minimal training criterion, not a clinical comparability guarantee. For reporting, we also keep the condition family  $ c_i $ and audit recall by c; this prevents the binary positive class from hiding differences among Parkinsonian, hemiplegic, abnormal-video, simulated-pathology, and risk-associated gait sources. A conservative family-aware gate  $ q(m, y, c) $ is included as an ablation because cross-family alignment is a screening-level regularizer and may suppress subtype-specific features.

Proposition 1 (single-source non-identifiability). Consider a fixed modality-label stratum  $ (m, y) $ with  $ |\mathcal{S}_{m,y}(\tau)| = 1 $. Let V be any feature observed only in that stratum, let T be a representation-suppression operator that removes or attenuates V, and let  $ \Delta_T $ denote the change in screening risk after applying T. There exist two latent data-generating explanations with the same observed distribution  $ P(X, Y, S, M) $: in one, V is acquisition nuisance tied to the only source; in the other, V is movement evidence for the screening label expressed in that source. The two explanations can have different  $ \Delta_T $ while inducing identical observations. Therefore no estimator using only the observed data can decide whether suppressing V removes nuisance or erases screening evidence. Source suppression is not identifiable in a single-source stratum; the defensible operation is to keep the examples for screening, skip source-suppression losses for that stratum, and report the missing support.

## Claim Boundary

A useful representation in this paper preserves pathological gait discriminability while reducing recoverable source information under support-admissible strata. The claim is made at the level of screening from heterogeneous public gait sources with unpaired modalities. SourceGuard-Gait therefore reports screening utility, support validity, and residual source recoverability together, so that each robustness statement is tied to the evidence available for that stratum.