const fs = require("fs");
const os = require("os");
const path = require("path");
const crypto = require("crypto");
const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");
const { GoogleGenAI } = require("@google/genai");

admin.initializeApp();

const geminiApiKey = defineSecret("GEMINI_API_KEY");

const FREE_STORY_MODEL = "gemini-3.5-flash-lite";
const FREE_TTS_MODEL = "gemini-3.1-flash-tts-preview";

function isVideoModelEntry(model) {
  const name = String(model?.name || "").toLowerCase();
  const actions = Array.isArray(model?.supportedActions)
    ? model.supportedActions.map((a) => String(a).toLowerCase())
    : [];
  const supportsPredictLongRunning =
    actions.includes("predictlongrunning") || actions.includes("generatevideos");
  const isKnownVideoFamily =
    name.includes("veo") || (name.includes("omni") && supportsPredictLongRunning);
  return supportsPredictLongRunning || isKnownVideoFamily;
}

function isFreeEligibleVideoModel(model) {
  const name = String(model?.name || "").toLowerCase();
  // Veo and paid-tier video models require billing unless explicitly enabled on an eligible free/grant tier.
  if (process.env.FREE_VIDEO_QUOTA_ENABLED === "true") {
    return isVideoModelEntry(model);
  }
  return name.includes("free") && isVideoModelEntry(model);
}

async function listDiscoveredVideoModels(ai) {
  const pager = await ai.models.list();
  const discovered = [];
  for await (const model of pager) {
    if (isVideoModelEntry(model)) {
      discovered.push({
        name: String(model.name || "").replace(/^models\//, ""),
        displayName: model.displayName || model.name || "",
        supportedActions: model.supportedActions || [],
        freeEligible: isFreeEligibleVideoModel(model),
      });
    }
  }
  return discovered;
}

async function saveJobRecord(jobId, data) {
  try {
    await admin.firestore().collection("video_jobs").doc(jobId).set(
      {
        ...data,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
  } catch (_) {
    // Firestore job audit persistence is optional if Firestore isn't provisioned for this project.
  }
}

/**
 * Dynamically discovers available video generation models on the configured API key
 * and strictly reports free-tier eligibility without enabling billing automatically.
 */
exports.discoverVideoModels = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [geminiApiKey],
    timeoutSeconds: 30,
  },
  async () => {
    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });
    try {
      const discovered = await listDiscoveredVideoModels(ai);
      const freeModels = discovered.filter((m) => m.freeEligible);
      const freeEligible = freeModels.length > 0;
      const recommendedModel = freeModels[0]?.name || discovered[0]?.name || null;

      return {
        freeEligible,
        billingRequired: !freeEligible && discovered.length > 0,
        recommendedModel,
        discoveredModels: discovered,
        statusMessage: freeEligible
          ? `Eligible video model ready: ${recommendedModel}`
          : "Free video generation is currently unavailable. Available video models (such as Google Veo) require a paid billing tier or eligible free grant.",
      };
    } catch (err) {
      const msg = String(err?.message || err);
      if (msg.includes("429") || msg.toLowerCase().includes("quota")) {
        return {
          freeEligible: false,
          billingRequired: false,
          recommendedModel: null,
          discoveredModels: [],
          statusMessage: `Free video generation is currently unavailable (quota limit: ${msg}).`,
        };
      }
      throw new HttpsError("internal", `Failed to inspect available video models: ${msg}`);
    }
  }
);

/**
 * Starts an asynchronous text-to-video or image-to-video operation when free-tier eligible.
 * Never automatically invokes paid billing models.
 */
exports.startVideoGenerationJob = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [geminiApiKey],
    timeoutSeconds: 60,
  },
  async (request) => {
    const prompt = typeof request.data?.prompt === "string" ? request.data.prompt.trim() : "";
    const aspectRatio = request.data?.aspectRatio === "16:9" ? "16:9" : "9:16";
    const durationSeconds = Math.min(Math.max(Number(request.data?.durationSeconds || 5), 4), 10);
    const sceneIndex = Number(request.data?.sceneIndex || 0);
    const projectId = typeof request.data?.projectId === "string" ? request.data.projectId : "";
    const imageBase64 = typeof request.data?.imageBase64 === "string" ? request.data.imageBase64 : "";
    const referenceImagesBase64 = Array.isArray(request.data?.referenceImagesBase64)
      ? request.data.referenceImagesBase64.filter((item) => typeof item === "string" && item.length > 0).slice(0, 3)
      : [];

    if (!prompt || prompt.length > 2500) {
      throw new HttpsError("invalid-argument", "Video prompt must be between 1 and 2500 characters.");
    }

    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });
    const discovered = await listDiscoveredVideoModels(ai);
    const requestedModel = typeof request.data?.model === "string" ? request.data.model.trim() : "";
    const selected =
      discovered.find((m) => m.name === requestedModel && m.freeEligible) ||
      discovered.find((m) => m.freeEligible);

    if (!selected) {
      throw new HttpsError(
        "failed-precondition",
        "Free video generation is currently unavailable. No free-tier video model is eligible on this project."
      );
    }

    const jobId = crypto.randomUUID();
    const generateParams = {
      model: selected.name,
      prompt,
      config: {
        aspectRatio,
        resolution: "720p",
        durationSeconds,
        numberOfVideos: 1,
      },
    };

    if (imageBase64) {
      generateParams.image = {
        imageBytes: imageBase64,
        mimeType: "image/png",
      };
    }

    if (referenceImagesBase64.length > 0) {
      generateParams.config.referenceImages = referenceImagesBase64.map((img) => ({
        image: {
          imageBytes: img,
          mimeType: "image/png",
        },
        referenceType: "ASSET",
      }));
    }

    try {
      const operation = await ai.models.generateVideos(generateParams);
      await saveJobRecord(jobId, {
        jobId,
        projectId,
        sceneIndex,
        model: selected.name,
        operationName: operation.name,
        status: "RUNNING",
        aspectRatio,
        durationSeconds,
      });

      return {
        jobId,
        operationName: operation.name,
        model: selected.name,
        status: "RUNNING",
      };
    } catch (err) {
      const message = String(err?.message || err);
      await saveJobRecord(jobId, {
        jobId,
        projectId,
        sceneIndex,
        model: selected.name,
        status: "FAILED",
        error: message,
      });
      if (message.includes("429") || message.toLowerCase().includes("quota")) {
        throw new HttpsError(
          "resource-exhausted",
          `Free video generation is currently unavailable (${message}).`
        );
      }
      if (message.toLowerCase().includes("billing") || message.includes("403")) {
        throw new HttpsError(
          "failed-precondition",
          `Free video generation is currently unavailable: ${message}`
        );
      }
      throw new HttpsError("internal", `Video generation start failed: ${message}`);
    }
  }
);

/**
 * Polls a running Veo / video generation operation by operationName.
 */
exports.pollVideoGenerationJob = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [geminiApiKey],
    timeoutSeconds: 30,
  },
  async (request) => {
    const operationName = typeof request.data?.operationName === "string" ? request.data.operationName.trim() : "";
    const jobId = typeof request.data?.jobId === "string" ? request.data.jobId.trim() : "";
    if (!operationName) {
      throw new HttpsError("invalid-argument", "operationName is required.");
    }

    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });
    try {
      const operation = await ai.operations.getVideosOperation({
        operation: { name: operationName },
      });

      if (operation.error) {
        const msg = operation.error.message || "Video generation operation failed.";
        if (jobId) {
          await saveJobRecord(jobId, { status: "FAILED", error: msg });
        }
        return {
          done: true,
          status: "FAILED",
          operationName,
          error: msg,
        };
      }

      if (!operation.done) {
        return {
          done: false,
          status: "RUNNING",
          operationName,
        };
      }

      const generatedVideo = operation.response?.generatedVideos?.[0];
      if (!generatedVideo?.video) {
        if (jobId) {
          await saveJobRecord(jobId, { status: "FAILED", error: "No video returned." });
        }
        return {
          done: true,
          status: "FAILED",
          operationName,
          error: "Operation completed but returned no video file.",
        };
      }

      if (jobId) {
        await saveJobRecord(jobId, { status: "COMPLETED" });
      }

      return {
        done: true,
        status: "COMPLETED",
        operationName,
        mimeType: generatedVideo.video.mimeType || "video/mp4",
      };
    } catch (err) {
      const message = String(err?.message || err);
      if (message.includes("429") || message.toLowerCase().includes("quota")) {
        throw new HttpsError("resource-exhausted", `Quota exceeded while polling: ${message}`);
      }
      throw new HttpsError("internal", `Failed to poll video operation: ${message}`);
    }
  }
);

/**
 * App-Check-verified HTTPS asset downloader that fetches the finished MP4 from Gemini API
 * server-side using the secret API key and streams MP4 bytes directly to the Android device.
 */
exports.downloadVideoAsset = onRequest(
  {
    region: "us-central1",
    secrets: [geminiApiKey],
    timeoutSeconds: 120,
  },
  async (req, res) => {
    const appCheckToken = req.header("X-Firebase-AppCheck");
    if (!appCheckToken) {
      res.status(401).json({ error: "Missing Firebase App Check token." });
      return;
    }

    try {
      await admin.appCheck().verifyToken(appCheckToken);
    } catch (err) {
      res.status(403).json({ error: "Invalid Firebase App Check token." });
      return;
    }

    const operationName = typeof req.query.operationName === "string" ? req.query.operationName.trim() : "";
    if (!operationName) {
      res.status(400).json({ error: "Missing operationName query parameter." });
      return;
    }

    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });
    const tmpFile = path.join(os.tmpdir(), `veo_${Date.now()}_${crypto.randomBytes(4).toString("hex")}.mp4`);

    try {
      const operation = await ai.operations.getVideosOperation({
        operation: { name: operationName },
      });
      const generatedVideo = operation.response?.generatedVideos?.[0];
      if (!operation.done || !generatedVideo?.video) {
        res.status(409).json({ error: "Video asset is not ready yet." });
        return;
      }

      await ai.files.download({
        file: generatedVideo.video,
        downloadPath: tmpFile,
      });

      res.setHeader("Content-Type", "video/mp4");
      res.setHeader("Content-Disposition", 'attachment; filename="ai_scene.mp4"');
      const stream = fs.createReadStream(tmpFile);
      stream.on("close", () => {
        fs.unlink(tmpFile, () => {});
      });
      stream.pipe(res);
    } catch (err) {
      fs.unlink(tmpFile, () => {});
      res.status(500).json({ error: String(err?.message || err) });
    }
  }
);

exports.generateStoryBackup = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [geminiApiKey],
    timeoutSeconds: 60,
  },
  async (request) => {
    const topic = typeof request.data?.topic === "string" ? request.data.topic.trim() : "";
    const durationMinutes = Number(request.data?.durationMinutes || 1);
    const language = typeof request.data?.language === "string" ? request.data.language : "English";

    if (!topic || topic.length > 2000) {
      throw new HttpsError("invalid-argument", "Provide a story prompt between 1 and 2000 characters.");
    }

    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });

    try {
      const response = await ai.models.generateContent({
        model: FREE_STORY_MODEL,
        contents: `Write a structured scene-by-scene story in ${language} for a ${durationMinutes}-minute video about: ${topic}. Return JSON with title, characterBible, visualStyle, and scenes[].`,
        config: {
          responseMimeType: "application/json",
        },
      });
      return {
        model: FREE_STORY_MODEL,
        json: response.text || "{}",
      };
    } catch (err) {
      const message = String(err?.message || err);
      if (message.includes("429") || message.toLowerCase().includes("quota")) {
        throw new HttpsError("resource-exhausted", `Gemini free-tier quota limit reached: ${message}`);
      }
      throw new HttpsError("internal", `Gemini backend request failed: ${message}`);
    }
  }
);

exports.synthesizeSpeechBackup = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [geminiApiKey],
    timeoutSeconds: 60,
  },
  async (request) => {
    const text = typeof request.data?.text === "string" ? request.data.text.trim() : "";
    const voiceName = typeof request.data?.voiceName === "string" ? request.data.voiceName : "Kore";

    if (!text || text.length > 1000) {
      throw new HttpsError("invalid-argument", "Speech chunk text must be 1 to 1000 characters.");
    }

    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });

    try {
      const response = await ai.models.generateContent({
        model: FREE_TTS_MODEL,
        contents: text,
        config: {
          responseModalities: ["AUDIO"],
          speechConfig: {
            voiceConfig: {
              prebuiltVoiceConfig: { voiceName },
            },
          },
        },
      });

      const part = response.candidates?.[0]?.content?.parts?.find((p) => p.inlineData?.data);
      if (!part?.inlineData) {
        throw new HttpsError("internal", "Gemini TTS returned no inline audio data.");
      }

      return {
        model: FREE_TTS_MODEL,
        mimeType: part.inlineData.mimeType || "audio/L16;rate=24000",
        base64Audio: part.inlineData.data,
      };
    } catch (err) {
      if (err instanceof HttpsError) throw err;
      const message = String(err?.message || err);
      if (message.includes("429") || message.toLowerCase().includes("quota")) {
        throw new HttpsError("resource-exhausted", `Gemini TTS free-tier limit reached: ${message}`);
      }
      throw new HttpsError("internal", `Gemini TTS backend failed: ${message}`);
    }
  }
);
