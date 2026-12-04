# Evaluator questions

**What learns from data?** A 209-parameter regression network learns expected DC power from irradiation, ambient temperature, and module temperature. A separate rule compares its output with observations and tracks persistent residuals.

**How was leakage avoided?** Calendar dates were split before inverter selection, training statistics, or model fitting. Representative INT8 vectors came from training. Thresholds and quantization variants were compared on validation. The held-out test dates were used for the reported comparisons.

**Why compare with a linear model?** Irradiation explains much of inverter output. A simple baseline makes it possible to see when the additional features and nonlinear model improve predictions. Daily results in the report show variation across dates.

**Does Inspect identify dirt?** It identifies sustained underperformance under supported weather. Shading, soiling, equipment problems, or model error can cause the same residual. The paired experiment uses controlled loss injections and original observations without verified fault labels.

**What does INT8 buy?** It uses signed integer model inputs, weights, activations, and outputs, with INT32 biases. Actual FlatBuffer bytes and measured device timing establish the trade-off for this particular model and runtime.

**Is the phone a microcontroller?** It is the edge device in this project. The small integer model uses TinyML techniques. Any school requirement for a physical microcontroller needs separate approval or deployment evidence.
