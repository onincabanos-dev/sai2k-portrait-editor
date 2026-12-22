(() => {
  const urlInput = document.getElementById("cloudGatewayUrl");
  const testButton = document.getElementById("testCloudConnection");
  const status = document.getElementById("cloudConnectionStatus");
  if (!urlInput || !testButton || !status) return;

  const savedUrl = localStorage.getItem("sai2kCloudGatewayUrl");
  if (savedUrl) urlInput.value = savedUrl;

  testButton.addEventListener("click", async () => {
    const raw = urlInput.value.trim().replace(/\\/+$/, "");
    let parsed;
    try {
      parsed = new URL(raw);
    } catch {
      status.textContent = "Enter a valid HTTPS gateway URL first.";
      return;
    }
    if (parsed.protocol !== "https:" && parsed.hostname !== "localhost") {
      status.textContent = "For safety, the cloud gateway must use HTTPS.";
      return;
    }

    testButton.disabled = true;
    testButton.textContent = "Testing…";
    status.textContent = "Checking the gateway. No portrait image is being uploaded.";
    try {
      const response = await fetch(raw + "/api/health", {
        method: "GET",
        headers: { "Accept": "application/json" },
        cache: "no-store"
      });
      const data = await response.json();
      if (!response.ok || !data.ok) {
        throw new Error(data.error || "Gateway returned HTTP " + response.status);
      }
      localStorage.setItem("sai2kCloudGatewayUrl", raw);
      status.textContent = data.providerConfigured
        ? "CONNECTED · " + data.service + " · provider key detected on server (" + data.model + "). No image was uploaded."
        : "GATEWAY ONLINE · " + data.service + " · server-side provider key is not configured yet. No image was uploaded.";
    } catch (error) {
      status.textContent = "CONNECTION FAILED · " + error.message + " · Check the deployed URL and /api/health route.";
    } finally {
      testButton.disabled = false;
      testButton.textContent = "Test cloud connection";
    }
  });
})();
