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

  // Read-only jersey-candidate scan: groups lower-body pixels by coarse color buckets.
  // This is a diagnostic aid, not a verified garment mask; it never changes pixels.
  const regionButton = document.createElement("button");
  regionButton.type = "button";
  regionButton.className = "secondary-button";
  regionButton.textContent = "Analyze jersey candidates";
  regionButton.style.marginTop = "8px";
  const regionResult = document.createElement("p");
  regionResult.className = "file-info";
  regionResult.textContent = "Select a decoded player, then scan lower-portrait color regions. This test does not edit pixels.";
  sampleResult.insertAdjacentElement("afterend", regionButton);
  regionButton.insertAdjacentElement("afterend", regionResult);

  // Region inspector: read-only measurements for each of the eight largest candidates.
  const regionInspector = document.createElement("div");
  regionInspector.style.marginTop = "10px";
  regionInspector.hidden = true;
  const regionLabel = document.createElement("label");
  regionLabel.className = "field-label";
  regionLabel.textContent = "INSPECT CANDIDATE REGION";
  const regionSelect = document.createElement("select");
  regionSelect.className = "text-field";
  regionSelect.setAttribute("aria-label", "Select candidate region");
  const regionDetails = document.createElement("p");
  regionDetails.className = "file-info";
  regionDetails.textContent = "Run the candidate scan to inspect region measurements.";
  regionInspector.append(regionLabel, regionSelect, regionDetails);
  regionResult.insertAdjacentElement("afterend", regionInspector);
  let inspectedRegions = [];
  function showRegionDetails() {
    const index = Number(regionSelect.value);
    const r = inspectedRegions[index];
    if (!r) {
      regionDetails.textContent = "No region selected.";
      return;
    }
    const boxWidth = r.maxX - r.minX + 1;
    const boxHeight = r.maxY - r.minY + 1;
    const boxArea = boxWidth * boxHeight;
    const density = boxArea ? (r.count / boxArea * 100).toFixed(1) : "0.0";
    regionDetails.textContent =
      "REGION #" + (index + 1) +
      " · pixels: " + r.count.toLocaleString() +
      " · average RGB: (" + r.r + ", " + r.g + ", " + r.b + ")" +
      " · bounds: (" + r.minX + ", " + r.minY + ")–(" + r.maxX + ", " + r.maxY + ")" +
      " · box: " + boxWidth + " × " + boxHeight +
      " · box fill: " + density + "%" +
      " · center: (" + Math.round((r.minX + r.maxX) / 2) + ", " + Math.round((r.minY + r.maxY) / 2) + ")" +
      ". Measurements only; not a confirmed jersey classification.";
  }
  regionSelect.addEventListener("change", showRegionDetails);

  const candidateMapButton = document.getElementById("candidateMapButton");
  const candidateMapCanvas = document.getElementById("candidateMapCanvas");
  let candidateMapVisible = false;
  if (candidateMapButton && candidateMapCanvas) {
    candidateMapButton.addEventListener("click", () => {
      candidateMapVisible = !candidateMapVisible;
      candidateMapCanvas.hidden = !candidateMapVisible;
      candidateMapButton.textContent = candidateMapVisible ? "Hide candidate map" : "Show candidate map";
    });
  }

  // Static overlay controls live in index.html so they remain visible even if setup changes.
  const overlayButton = document.getElementById("candidateOverlayButton");
  const overlayCanvas = document.getElementById("candidateOverlayCanvas");
  let overlayVisible = false;
  if (overlayButton && overlayCanvas) {
    overlayButton.addEventListener("click", () => {
      const source = document.getElementById("selectedPlayerCanvas");
      const selected = document.getElementById("selectedPlayerPreview");
      if (!source || !selected || selected.hidden) {
        regionResult.textContent = "Select a decoded player portrait first.";
        return;
      }
      overlayVisible = !overlayVisible;
      overlayCanvas.hidden = !overlayVisible;
      overlayButton.textContent = overlayVisible ? "Hide candidate overlay" : "Show candidate overlay";
      if (!overlayVisible) return;
      const w = source.width, h = source.height;
      const pixels = source.getContext("2d", { willReadFrequently: true }).getImageData(0, 0, w, h);
      const output = overlayCanvas.getContext("2d");
      output.clearRect(0, 0, w, h);
      output.drawImage(source, 0, 0);
      const tint = output.createImageData(w, h);
      let highlighted = 0;
      for (let y = 112; y < h; y++) {
        for (let x = 20; x < w - 20; x++) {
          const p = (y * w + x) * 4;
          const r = pixels.data[p], g = pixels.data[p + 1], b = pixels.data[p + 2], a = pixels.data[p + 3];
          if (a > 8 && b >= 65 && b > r * 1.3 && b > g * 1.12) {
            tint.data[p] = 255;
            tint.data[p + 1] = 70;
            tint.data[p + 2] = 45;
            tint.data[p + 3] = 155;
            highlighted++;
          }
        }
      }
      output.putImageData(tint, 0, 0);
      regionResult.textContent = "CANDIDATE OVERLAY · " + highlighted.toLocaleString() +
        " blue-dominant pixels highlighted in red. Heuristic preview only; some highlighted pixels may be graphics, shadows, or non-jersey areas. Original portrait unchanged.";
    });
  }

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
      const bucket = new Int16Array(w * h);
      bucket.fill(-1);
      let visible = 0;
      // Focus on the lower/central portrait where the torso is expected.
      for (let y = 112; y < h; y++) {
        for (let x = 20; x < w - 20; x++) {
          const i = y * w + x, k = i * 4;
          if (data[k + 3] <= 8) continue;
          const r = data[k], g = data[k + 1], b = data[k + 2];
          // 4-bit RGB buckets retain both white and colored fabric regions.
          bucket[i] = ((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4);
          visible++;
        }
      }
      const seen = new Uint8Array(w * h);
      const queue = new Int32Array(w * h);
      const regions = [];
      for (let y = 112; y < h; y++) {
        for (let x = 20; x < w - 20; x++) {
          const seed = y * w + x;
          if (bucket[seed] < 0 || seen[seed]) continue;
          const key = bucket[seed];
          let head = 0, tail = 0, minX = x, maxX = x, minY = y, maxY = y;
          let sumR = 0, sumG = 0, sumB = 0;
          const members = [];
          seen[seed] = 1;
          queue[tail++] = seed;
          while (head < tail) {
            const idx = queue[head++], px = idx % w, py = Math.floor(idx / w), p = idx * 4;
            if (px < minX) minX = px;
            if (px > maxX) maxX = px;
            if (py < minY) minY = py;
            if (py > maxY) maxY = py;
            sumR += data[p]; sumG += data[p + 1]; sumB += data[p + 2];
            members.push(idx);
            const neighbors = [idx - 1, idx + 1, idx - w, idx + w];
            for (let n = 0; n < 4; n++) {
              const ni = neighbors[n], nx = ni % w, ny = Math.floor(ni / w);
              if (ni < 0 || ni >= w * h || nx < 20 || nx >= w - 20 || ny < 112 || ny >= h) continue;
              if ((n === 0 && px === 20) || (n === 1 && px === w - 21)) continue;
              if (!seen[ni] && bucket[ni] === key) {
                seen[ni] = 1;
                queue[tail++] = ni;
              }
            }
          }
          if (tail >= 8) regions.push({
            count: tail, minX, minY, maxX, maxY, members,
            r: Math.round(sumR / tail), g: Math.round(sumG / tail), b: Math.round(sumB / tail)
          });
        }
      }
      regions.sort((a, b) => b.count - a.count);
      inspectedRegions = regions.slice(0, 8);
      regionSelect.replaceChildren();
      inspectedRegions.forEach((region, index) => {
        const option = document.createElement("option");
        option.value = String(index);
        option.textContent = "Region #" + (index + 1) + " · " + region.count.toLocaleString() + " px";
        regionSelect.append(option);
      });
      regionInspector.hidden = inspectedRegions.length === 0;
      showRegionDetails();
      const largest = regions.slice(0, 8).map((r, i) =>
        (i + 1) + ". " + r.count + " px · RGB(" + r.r + "," + r.g + "," + r.b + ") · bounds (" +
        r.minX + "," + r.minY + ")–(" + r.maxX + "," + r.maxY + ")"
      );
      regionResult.textContent = "LOWER-PORTRAIT COLOR SCAN · " + visible.toLocaleString() +
        " visible pixels checked · " + regions.length + " connected color regions (8 px minimum). " +
        (largest.length ? "Largest candidates: " + largest.join(" | ") : "No sizeable regions found.") +
        " Diagnostic only: color regions are not guaranteed to be jersey fabric; no pixels were changed.";
      if (candidateMapButton && candidateMapCanvas) {
        const top = regions.slice(0, 8);
        const mapCtx = candidateMapCanvas.getContext("2d");
        candidateMapCanvas.width = w;
        candidateMapCanvas.height = h;
        mapCtx.clearRect(0, 0, w, h);
        mapCtx.drawImage(canvas, 0, 0);
        const colors = ["#ff5252", "#40c4ff", "#ffd740", "#69f0ae", "#e040fb", "#ff9100", "#7c4dff", "#ffffff"];
        top.forEach((region, index) => {
          const color = colors[index];
          mapCtx.fillStyle = color;
          mapCtx.globalAlpha = 0.62;
          for (const pixelIndex of region.members) {
            mapCtx.fillRect(pixelIndex % w, Math.floor(pixelIndex / w), 1, 1);
          }
          mapCtx.globalAlpha = 1;
          const cx = (region.minX + region.maxX) / 2;
          const cy = (region.minY + region.maxY) / 2;
          mapCtx.font = "bold 12px sans-serif";
          mapCtx.lineWidth = 3;
          mapCtx.strokeStyle = "#090b10";
          mapCtx.strokeText("#" + (index + 1), cx, cy);
          mapCtx.fillStyle = color;
          mapCtx.fillText("#" + (index + 1), cx, cy);
        });
        candidateMapButton.hidden = top.length === 0;
        candidateMapCanvas.hidden = true;
        candidateMapVisible = false;
        candidateMapButton.textContent = "Show candidate map";
      }
    } catch (error) {
      regionResult.textContent = "Jersey-candidate scan failed: " + error.message;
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