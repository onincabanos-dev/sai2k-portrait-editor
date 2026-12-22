export default function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");

  if (req.method === "OPTIONS") return res.status(204).end();
  if (req.method !== "GET") {
    res.setHeader("Allow", "GET, OPTIONS");
    return res.status(405).json({ ok: false, error: "Method not allowed" });
  }

  return res.status(200).json({
    ok: true,
    service: "SAI2K Cloud AI Gateway",
    stage: "connection-check",
    provider: "OpenAI Images API",
    providerConfigured: Boolean(process.env.OPENAI_API_KEY),
    model: "gpt-image-2.6-sunburst",
    message: process.env.OPENAI_API_KEY
      ? "Gateway is online and provider credentials are configured."
      : "Gateway is online, but the server-side provider key is not configured."
  });
}
