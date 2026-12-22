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