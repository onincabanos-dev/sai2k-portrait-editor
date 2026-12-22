(() => {
  const teamSelect = document.getElementById("jerseyTeam");
  const editionSelect = document.getElementById("jerseyEdition");
  const jerseyInput = document.getElementById("jerseyInput");
  const jerseyPreview = document.getElementById("jerseyPreview");
  const jerseyEmpty = document.getElementById("jerseyEmpty");
  const jerseyInfo = document.getElementById("jerseyInfo");
  const teamJerseyInfo = document.getElementById("teamJerseyInfo");
  const pngMode = document.getElementById("pngMode");
  const teamMode = document.getElementById("teamMode");
  const pngPanel = document.getElementById("pngSourcePanel");
  const teamPanel = document.getElementById("teamSourcePanel");
  const divisions = [["ATLANTIC DIVISION",["Boston Celtics","Brooklyn Nets","New York Knicks","Philadelphia 76ers","Toronto Raptors"]],["CENTRAL DIVISION",["Chicago Bulls","Cleveland Cavaliers","Detroit Pistons","Indiana Pacers","Milwaukee Bucks"]],["SOUTHEAST DIVISION",["Atlanta Hawks","Charlotte Hornets","Miami Heat","Orlando Magic","Washington Wizards"]],["NORTHWEST DIVISION",["Denver Nuggets","Minnesota Timberwolves","Oklahoma City Thunder","Portland Trail Blazers","Utah Jazz"]],["PACIFIC DIVISION",["Golden State Warriors","LA Clippers","Los Angeles Lakers","Phoenix Suns","Sacramento Kings"]],["SOUTHWEST DIVISION",["Dallas Mavericks","Houston Rockets","Memphis Grizzlies","New Orleans Pelicans","San Antonio Spurs"]]];
  let activeSource = "png";
  let previewUrl = null;

  for (const [divisionName, divisionTeams] of divisions) {
    const group = document.createElement("optgroup");
    group.label = divisionName;
    for (const team of divisionTeams) {
      const option = document.createElement("option");
      option.value = team;
      option.textContent = team;
      group.append(option);
    }
    teamSelect.append(group);
  }

  function setSource(source) {
    activeSource = source;
    const isPng = source === "png";
    pngMode.classList.toggle("active", isPng);
    teamMode.classList.toggle("active", !isPng);
    pngMode.setAttribute("aria-checked", String(isPng));
    teamMode.setAttribute("aria-checked", String(!isPng));
    pngPanel.hidden = !isPng;
    teamPanel.hidden = isPng;
    if (isPng) {
      if (jerseyInput.files && jerseyInput.files[0]) {
        jerseyInfo.textContent = jerseyInput.files[0].name + " · PNG/JPG reference selected";
      } else {
        jerseyInfo.textContent = "No jersey reference selected";
      }
    } else {
      teamJerseyInfo.textContent = teamSelect.value
        ? teamSelect.value + " · " + editionLabel() + " · jersey asset preview is not bundled yet"
        : "No team selected";
    }
  }

  pngMode.addEventListener("click", () => setSource("png"));
  teamMode.addEventListener("click", () => setSource("team"));

  function editionLabel() {
    return editionSelect.value === "association" ? "Association Edition (White)" : "Icon Edition (Team Color)";
  }

  editionSelect.addEventListener("change", () => {
    if (teamSelect.value) teamJerseyInfo.textContent = teamSelect.value + " · " + editionLabel() + " · jersey asset preview is not bundled yet";
  });

  teamSelect.addEventListener("change", () => {
    teamJerseyInfo.textContent = teamSelect.value
      ? teamSelect.value + " · " + editionLabel() + " · jersey asset preview is not bundled yet"
      : "No team selected";
  });

  jerseyInput.addEventListener("change", () => {
    const file = jerseyInput.files && jerseyInput.files[0];
    if (!file) return;
    if (!["image/png","image/jpeg"].includes(file.type)) {
      jerseyInfo.textContent = "Please choose a PNG or JPG jersey reference.";
      jerseyInput.value = "";
      return;
    }
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    previewUrl = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      jerseyPreview.src = previewUrl;
      jerseyPreview.hidden = false;
      jerseyEmpty.hidden = true;
      jerseyInfo.textContent = file.name + " · " + img.naturalWidth + " × " + img.naturalHeight;
    };
    img.onerror = () => {
      URL.revokeObjectURL(previewUrl);
      previewUrl = null;
      jerseyInfo.textContent = "Could not preview this image.";
    };
    img.src = previewUrl;
  });

  const analyzeButton = document.getElementById("analyzeTexture");
  const exportButton = document.getElementById("downloadDecodedPortrait");
  const analysisResult = document.getElementById("textureAnalysisResult");

  // Local pixel sampler: lets the user inspect RGBA values without uploading the PNG.
  const sampleButton = document.createElement("button");
  sampleButton.type = "button";
  sampleButton.className = "secondary-button";
  sampleButton.textContent = "Sample pixel on portrait";
  sampleButton.style.marginTop = "8px";
  const sampleResult = document.createElement("p");
  sampleResult.className = "file-info";
  sampleResult.textContent = "Pixel sampler is off. Select a player, then turn it on and tap a point on the portrait.";
  analysisResult.insertAdjacentElement("afterend", sampleButton);
  sampleButton.insertAdjacentElement("afterend", sampleResult);
  let sampling = false;
  sampleButton.addEventListener("click", () => {
    const selected = document.getElementById("selectedPlayerPreview");
    if (selected.hidden) {
      sampleResult.textContent = "Select a decoded player portrait first.";
      return;
    }
    sampling = !sampling;
    sampleButton.textContent = sampling ? "Stop pixel sampling" : "Sample pixel on portrait";
    sampleResult.textContent = sampling
      ? "SAMPLING ON · Tap a point on the decoded portrait above."
      : "Pixel sampler stopped.";
  });
  const sampleCanvas = document.getElementById("selectedPlayerCanvas");
  sampleCanvas.style.touchAction = "manipulation";
  sampleCanvas.addEventListener("pointerdown", (event) => {
    if (!sampling) return;
    const rect = sampleCanvas.getBoundingClientRect();
    const x = Math.max(0, Math.min(sampleCanvas.width - 1, Math.floor((event.clientX - rect.left) / rect.width * sampleCanvas.width)));
    const y = Math.max(0, Math.min(sampleCanvas.height - 1, Math.floor((event.clientY - rect.top) / rect.height * sampleCanvas.height)));
    try {
      const pixel = sampleCanvas.getContext("2d", { willReadFrequently: true }).getImageData(x, y, 1, 1).data;
      sampleResult.textContent = "Pixel (" + x + ", " + y + ") · R " + pixel[0] + " · G " + pixel[1] + " · B " + pixel[2] + " · A " + pixel[3] + (pixel[3] === 0 ? " · transparent" : pixel[3] < 255 ? " · translucent" : " · opaque");
    } catch (error) {
      sampleResult.textContent = "Could not sample this pixel: " + error.message;
    }
  });

  // Heuristic blue-region scan: reports connected blue-dominant pixel clusters without editing the portrait.
  const regionButton = document.createElement("button");
  regionButton.type = "button";
  regionButton.className = "secondary-button";
  regionButton.textContent = "Analyze color regions";
  regionButton.style.marginTop = "8px";
  const regionResult = document.createElement("p");
  regionResult.className = "file-info";
  regionResult.textContent = "Run this after selecting a decoded portrait to locate connected blue-dominant regions.";
  sampleResult.insertAdjacentElement("afterend", regionButton);
  regionButton.insertAdjacentElement("afterend", regionResult);

  regionButton.addEventListener("click", () => {
    const canvas = document.getElementById("selectedPlayerCanvas");
    const selected = document.getElementById("selectedPlayerPreview");
    if (selected.hidden) {
      regionResult.textContent = "Select a decoded player portrait first.";
      return;
    }
    try {
      const w = canvas.width, h = canvas.height;
      const data = canvas.getContext("2d", { willReadFrequently: true }).getImageData(0, 0, w, h).data;
      const mask = new Uint8Array(w * h);
      let candidateCount = 0;
      for (let i = 0; i < w * h; i++) {
        const k = i * 4, r = data[k], g = data[k + 1], b = data[k + 2], a = data[k + 3];
        if (a > 8 && b >= 65 && b > r * 1.3 && b > g * 1.12) {
          mask[i] = 1;
          candidateCount++;
        }
      }
      const seen = new Uint8Array(w * h);
      const queue = new Int32Array(w * h);
      const regions = [];
      for (let start = 0; start < mask.length; start++) {
        if (!mask[start] || seen[start]) continue;
        let head = 0, tail = 0, minX = w, minY = h, maxX = 0, maxY = 0, sumX = 0, sumY = 0;
        seen[start] = 1;
        queue[tail++] = start;
        while (head < tail) {
          const idx = queue[head++], x = idx % w, y = Math.floor(idx / w);
          if (x < minX) minX = x;
          if (x > maxX) maxX = x;
          if (y < minY) minY = y;
          if (y > maxY) maxY = y;
          sumX += x; sumY += y;
          const neighbors = [idx - 1, idx + 1, idx - w, idx + w];
          for (let n = 0; n < 4; n++) {
            const ni = neighbors[n];
            if (ni < 0 || ni >= mask.length) continue;
            if ((n === 0 && x === 0) || (n === 1 && x === w - 1)) continue;
            if (mask[ni] && !seen[ni]) {
              seen[ni] = 1;
              queue[tail++] = ni;
            }
          }
        }
        if (tail >= 4) regions.push({ count: tail, minX, minY, maxX, maxY, cx: sumX / tail, cy: sumY / tail });
      }
      regions.sort((a, b) => b.count - a.count);
      const largest = regions.slice(0, 6).map((r, i) =>
        (i + 1) + ". " + r.count + " px · bounds (" + r.minX + "," + r.minY + ")–(" + r.maxX + "," + r.maxY + ") · center (" + r.cx.toFixed(1) + "," + r.cy.toFixed(1) + ")"
      );
      regionResult.textContent = "BLUE-DOMINANT PIXEL SCAN · " + candidateCount.toLocaleString() +
        " candidate pixels · " + regions.length + " connected regions (4-neighbor, regions under 4 px omitted)." +
        (largest.length ? " Largest regions: " + largest.join(" | ") : " No connected blue regions found.") +
        " Heuristic only: blue pixels may be jersey, background, shadows, or graphics; no pixels were changed.";
    } catch (error) {
      regionResult.textContent = "Color-region analysis failed: " + error.message;
    }
  });

  analyzeButton.addEventListener("click", () => {
    const canvas = document.getElementById("selectedPlayerCanvas");
    const selected = document.getElementById("selectedPlayerPreview");
    if (selected.hidden) {
      analysisResult.textContent = "Select a decoded player portrait first.";
      return;
    }
    try {
      const ctx = canvas.getContext("2d", { willReadFrequently: true });
      const width = canvas.width;
      const height = canvas.height;
      const pixels = ctx.getImageData(0, 0, width, height).data;
      let minX = width, minY = height, maxX = -1, maxY = -1;
      let transparent = 0, translucent = 0, opaque = 0;
      for (let y = 0; y < height; y++) {
        for (let x = 0; x < width; x++) {
          const a = pixels[(y * width + x) * 4 + 3];
          if (a === 0) transparent++;
          else if (a === 255) opaque++;
          else translucent++;
          if (a > 8) {
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
          }
        }
      }
      const total = width * height;
      const bounds = maxX < 0 ? "none" : minX + "," + minY + " → " + maxX + "," + maxY;
      analysisResult.textContent =
        "Decoded texture: " + width + " × " + height +
        " · alpha bounds: " + bounds +
        " · opaque: " + opaque.toLocaleString() +
        " · translucent: " + translucent.toLocaleString() +
        " · transparent: " + transparent.toLocaleString() +
        " · visible coverage: " + ((opaque + translucent) / total * 100).toFixed(1) + "%." +
        " This scan measures transparency only; it does not identify the jersey region automatically.";
    } catch (error) {
      analysisResult.textContent = "Texture analysis failed: " + error.message;
    }
  });

  exportButton.addEventListener("click", () => {
    const canvas = document.getElementById("selectedPlayerCanvas");
    const selected = document.getElementById("selectedPlayerPreview");
    if (selected.hidden) {
      analysisResult.textContent = "Select a decoded player portrait first.";
      return;
    }
    const link = document.createElement("a");
    const code = (document.getElementById("selectedPlayerCode").textContent.match(/\\d+/) || ["player"])[0];
    link.download = "sai2k-decoded-portrait-" + code + ".png";
    link.href = canvas.toDataURL("image/png");
    link.click();
    analysisResult.textContent = "Decoded PNG export started. Original PORTRAIT.CDF remains unchanged.";
  });

  setSource(activeSource);
})();