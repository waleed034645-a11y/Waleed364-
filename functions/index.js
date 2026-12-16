const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");
const { GoogleGenAI } = require("@google/genai");

admin.initializeApp();

const geminiApiKey = defineSecret("GEMINI_API_KEY");

const FREE_STORY_MODEL = "gemini-3.5-flash-lite";
const FREE_TTS_MODEL = "gemini-3.1-flash-tts-preview";

/**
 * Validates input parameters and calls Gemini from a server-side Cloud Function
 * protected by Firebase App Check and Google Secret Manager (`GEMINI_API_KEY`).
 * Never invokes paid Veo video models or enables billing automatically.
 */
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
