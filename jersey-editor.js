(() => {
  const codeInput = document.getElementById("playerCode");
  const teamSelect = document.getElementById("jerseyTeam");
  const jerseyInput = document.getElementById("jerseyInput");
  const jerseyPreview = document.getElementById("jerseyPreview");
  const jerseyEmpty = document.getElementById("jerseyEmpty");
  const jerseyInfo = document.getElementById("jerseyInfo");
  const targetInfo = document.getElementById("targetInfo");
  const teams = [
    "Atlanta Hawks","Boston Celtics","Brooklyn Nets","Charlotte Hornets","Chicago Bulls",
    "Cleveland Cavaliers","Dallas Mavericks","Denver Nuggets","Detroit Pistons","Golden State Warriors",
    "Houston Rockets","Indiana Pacers","LA Clippers","Los Angeles Lakers","Memphis Grizzlies",
    "Miami Heat","Milwaukee Bucks","Minnesota Timberwolves","New Orleans Pelicans","New York Knicks",
    "Oklahoma City Thunder","Orlando Magic","Philadelphia 76ers","Phoenix Suns","Portland Trail Blazers",
    "Sacramento Kings","San Antonio Spurs","Toronto Raptors","Utah Jazz","Washington Wizards"
  ];
  for (const team of teams) {
    const option = document.createElement("option");
    option.value = team;
    option.textContent = team;
    teamSelect.append(option);
  }
  codeInput.addEventListener("input", () => {
    const code = codeInput.value.trim();
    targetInfo.textContent = code ? "Target player code: " + code + " · code will be retained in the intended workflow." : "Enter a player code, for example 0738.";
  });
  teamSelect.addEventListener("change", () => {
    jerseyInfo.textContent = teamSelect.value ? "Selected jersey team: " + teamSelect.value : "No team selected";
  });
  jerseyInput.addEventListener("change", () => {
    const file = jerseyInput.files && jerseyInput.files[0];
    if (!file) return;
    if (!["image/png","image/jpeg"].includes(file.type)) {
      jerseyInfo.textContent = "Please choose a PNG or JPG jersey reference.";
      jerseyInput.value = "";
      return;
    }
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      jerseyPreview.src = url;
      jerseyPreview.hidden = false;
      jerseyEmpty.hidden = true;
      jerseyInfo.textContent = file.name + " · " + img.naturalWidth + " × " + img.naturalHeight;
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      jerseyInfo.textContent = "Could not preview this image.";
    };
    img.src = url;
  });
})();