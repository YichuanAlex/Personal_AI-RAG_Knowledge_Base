<div style="text-align: center;"><img src="imgs/img_in_image_box_92_98_1128_446.jpg" alt="Image" width="84%" /></div>


<div style="text-align: center;">Figure 2: Training graph of SourceGuard-Gait. The metadata-filtered interface admits movement evidence, modality-specific encoders map multi-view sequence and IMU samples into a shared embedding, and the training objective combines screening, metric, group, source, alignment, and calibration terms. Source information shapes support-aware training and residual-source evaluation while screening prediction uses movement embeddings.</div>


<div style="text-align: center;"><img src="imgs/img_in_image_box_95_535_593_819.jpg" alt="Image" width="40%" /></div>


<div style="text-align: center;">Figure 3: Support-gated mini-batch routing. The support indicator  $ q(m, y) $ sends comparable examples to source-oriented losses, while the full movement batch remains available for screening and metric learning.</div>


## Learning Objective

The learning objective combines standard components with support-gated routing. Focal cross-entropy performs screening (Lin et al. 2017); triplet loss makes the embedding label-discriminative (Schroff, Kalenichenko, and Philbin 2015); group dispersion improves worst-group stability; a stratum-conditional GRL source loss and MMD alignment discourage source separability only where support permits; and a differentiable Brier-style calibration penalty encourages probabilistic calibration. Expected calibration error is used only as an evaluation metric.

Let  $ r_i = (m_i, y_i) $ be the main support route and let  $ \mathcal{R}^+ $ =  $ \{r : |S_r(\tau)| \geq 2\} $. For a mini-batch B, define  $ B_r = \{i \in B : r_i = r\} $,  $ B_{r,s} = \{i \in B_r : s_i = s\} $,  $ Z_{r,s} = \{z_i : i \in B_{r,s}\} $, and valid source-pair set  $ \mathcal{P}_r = \{(s, t) : s < t, |B_{r,s}| > 0, |B_{r,t}| > 0\} $. The source and MMD terms are

 $$ \mathcal{L}_{\mathrm{s r c}}=\sum_{r\in\mathcal{R}^{+}}\frac{1}{|B_{r}|}\sum_{i\in B_{r}}\mathrm{C E}(D_{r}(z_{i}),s_{i}), $$ 

 $$ \begin{array}{r l}{\mathcal{L}_{\mathrm{m m d}}=\displaystyle\sum_{r\in\mathcal{R}^{+}}\frac{1}{|\mathcal{P}_{r}|}\displaystyle\sum_{(s,t)\in\mathcal{P}_{r}}\mathrm{M M D}_{k}^{2}(Z_{r,s},Z_{r,t}).}\end{array} $$ 


<table border=1 style='margin: auto; word-wrap: break-word;'><tr><td style='text-align: center; word-wrap: break-word;'>Setting</td><td style='text-align: center; word-wrap: break-word;'>Value</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Embedding dimension</td><td style='text-align: center; word-wrap: break-word;'>256</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Sequence resolution</td><td style='text-align: center; word-wrap: break-word;'>$ 64 \times 64 $</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Training frames</td><td style='text-align: center; word-wrap: break-word;'>30</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Batch structure</td><td style='text-align: center; word-wrap: break-word;'>8 source-label groups  $ \times $ 4 instances</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Optimizer</td><td style='text-align: center; word-wrap: break-word;'>AdamW,  $ 5 \times 10^{-4} $ learning rate</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Triplet margin</td><td style='text-align: center; word-wrap: break-word;'>0.3</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Focal loss</td><td style='text-align: center; word-wrap: break-word;'>$ \gamma = 2 $,  $ \alpha = (0.9, 1.1) $</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Regularization weights</td><td style='text-align: center; word-wrap: break-word;'>group 0.1, source coefficient 0.2, MMD 0.1, Brier 0.05</td></tr><tr><td style='text-align: center; word-wrap: break-word;'>Decision rule</td><td style='text-align: center; word-wrap: break-word;'>fixed threshold 0.5</td></tr></table>

<div style="text-align: center;">Table 2: Training configuration used by SourceGuard-Gait.</div>


where routes with  $ B_{r} = \varnothing $ or  $ P_{r} = \varnothing $ are skipped. The source critic minimizes cross-entropy, while the encoder receives the reversed gradient through the GRL. For group dispersion,  $ G_{B} $ contains nonempty source-label-condition groups in the batch,  $ \ell_{g} $ is the mean screening loss in group g, and

 $$ \mathcal{L}_{\mathrm{g r p}}=|G_{B}|^{-1}\sum_{g\in G_{B}}(\ell_{g}-\bar{\ell})^{2}, $$ 

 $$ \mathcal{L}_{\mathrm{c a l}}=|B|^{-1}\sum_{i\in B}(\hat{p}_{i}-y_{i})^{2}. $$ 

Triplets use anchors and positives with the same screening label and condition family when available, negatives with the opposite label, and cross-source positives only in support-admissible strata. The family-aware ablation replaces r = (m, y) with r = (m, y, c). The encoder is trained with

 $$ \begin{aligned}\mathcal{L}&=\lambda_{cls}\mathcal{L}_{cls}+\lambda_{tri}\mathcal{L}_{tri}+\lambda_{grp}\mathcal{L}_{grp}\\&\quad+\lambda_{src}\mathcal{L}_{src}+\lambda_{mmd}\mathcal{L}_{mmd}+\lambda_{cal}\mathcal{L}_{cal}.\end{aligned} $$ 

## Residual Source Evaluation

The source critic used during training provides optimization pressure, while a separate frozen probe gives a stronger evaluation.