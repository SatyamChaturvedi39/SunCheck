# Offline evaluator demo

1. **Replay.** Enable airplane mode and open SunCheck Edge. Press **Step** once at the start of the selected day to show the historical timestamp and a low-light result. Select **5×** and press **Play** until daylight appears. Pause and point out the two traces and source time.
2. **Virtual Solar Lab.** Select **Low light** and press **Step**. Then select **Partial shading** and take three **Step** readings at 50% simulated loss. Show the original, simulated and expected values, and the Watch counter. The model receives the original weather on every step.
3. **Recovery.** Select **Restore observed power** and advance twice. Recovering and Normal depend on the observed residuals. Three source readings are 30 minutes apart from the first to the last, even if the replay takes only a few seconds.
4. **Manual analysis.** Enter `0.4` for irradiation, `30` for ambient temperature, and `40` for module temperature. Leave actual power blank to see expected power alone, or enter valid actual power for a single-reading status.
5. **Model.** Show the FP32 and INT8 sizes and held-out results. Select **Run device benchmark** and show the measured timing and Android device identity. Export the JSON. Explain that the experiment compares prediction error and responses to injected loss.
6. **Optional interaction.** Open **Light Lab**, select **Phone light sensor**, and capture dim and brighter room readings. Change room illumination to update the virtual output, or use the brightness slider. Show that lux is the sensor reading and PV power is simulated.
