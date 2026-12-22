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
  const teams = [
    "Atlanta Hawks","Boston Celtics","Brooklyn Nets","Charlotte Hornets","Chicago Bulls",
    "Cleveland Cavaliers","Dallas Mavericks","Denver Nuggets","Detroit Pistons","Golden State Warriors",
    "Houston Rockets","Indiana Pacers","LA Clippers","Los Angeles Lakers","Memphis Grizzlies",
    "Miami Heat","Milwaukee Bucks","Minnesota Timberwolves","New Orleans Pelicans","New York Knicks",
    "Oklahoma City Thunder","Orlando Magic","Philadelphia 76ers","Phoenix Suns","Portland Trail Blazers",
    "Sacramento Kings","San Antonio Spurs","Toronto Raptors","Utah Jazz","Washington Wizards"
  ];
  let activeSource = "png";
  let previewUrl = null;

  for (const team of teams) {
    const option = document.createElement("option");
    option.value = team;
    option.textContent = team;
    teamSelect.append(option);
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

  setSource(activeSource);
})();