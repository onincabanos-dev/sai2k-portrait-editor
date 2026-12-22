const cdfInput = document.getElementById("cdfInput");
const cdfInfo = document.getElementById("cdfInfo");
const cdfResults = document.getElementById("cdfResults");
const extractList = document.getElementById("extractList");
const cdfProgress = document.getElementById("cdfProgress");

function findAll(bytes, signature, start = 0) {
  const found = [];
  for (let i = start; i <= bytes.length - signature.length; i++) {
    let ok = true;
    for (let j = 0; j < signature.length; j++) {
      if (bytes[i + j] !== signature[j]) { ok = false; break; }
    }
    if (ok) found.push(i);
  }
  return found;
}
function findZlibHeaders(bytes) {
  const found = [];
  for (let i = 0; i < bytes.length - 1; i++) {
    const cmf = bytes[i], flg = bytes[i + 1];
    if ((cmf & 15) === 8 && ((cmf << 8) + flg) % 31 === 0 && !(flg & 32)) found.push(i);
  }
  return found;
}
function saveBytes(bytes, filename, mime) {
  const url = URL.createObjectURL(new Blob([bytes], { type: mime }));
  const a = document.createElement("a");
  a.href = url; a.download = filename; a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1500);
}
function extractRawImages(bytes) {
  const items = [];
  const png = [137,80,78,71,13,10,26,10];
  for (const offset of findAll(bytes, png)) {
    const endSig = [73,69,78,68,174,66,96,130];
    const ends = findAll(bytes, endSig, offset + 8);
    if (ends.length) {
      const end = ends[0] + endSig.length;
      items.push({ offset, end, ext: "png", mime: "image/png" });
    }
  }
  const jpg = [255,216,255];
  for (const offset of findAll(bytes, jpg)) {
    let end = -1;
    for (let i = offset + 3; i < bytes.length - 1; i++) {
      if (bytes[i] === 255 && bytes[i + 1] === 217) { end = i + 2; break; }
    }
    if (end > offset) items.push({ offset, end, ext: "jpg", mime: "image/jpeg" });
  }
  return items.sort((a,b) => a.offset - b.offset);
}
cdfInput.addEventListener("change", async () => {
  const file = cdfInput.files && cdfInput.files[0];
  if (!file) return;
  cdfInfo.textContent = "Reading " + file.name + "…";
  cdfProgress.textContent = "Analyzing file structure locally in your browser. Your file is not uploaded.";
  cdfResults.replaceChildren();
  extractList.replaceChildren();
  const bytes = new Uint8Array(await file.arrayBuffer());
  const zlib = findZlibHeaders(bytes);
  const images = extractRawImages(bytes);
  const first = Array.from(bytes.slice(0, 16)).map(x => x.toString(16).padStart(2,"0")).join(" ");
  cdfInfo.textContent = file.name + " · " + bytes.length.toLocaleString() + " bytes";
  const facts = [
    "Header bytes: " + (first || "unavailable"),
    "Possible zlib stream headers: " + zlib.length,
    "Raw embedded PNG/JPG candidates: " + images.length
  ];
  for (const fact of facts) {
    const li = document.createElement("li"); li.textContent = fact; cdfResults.append(li);
  }
  if (images.length) {
    images.forEach((item, index) => {
      const row = document.createElement("div"); row.className = "extract-row";
      const label = document.createElement("span");
      label.textContent = "Image " + (index + 1) + " · " + item.ext.toUpperCase() + " · offset " + item.offset.toLocaleString();
      const button = document.createElement("button"); button.className = "secondary-button"; button.textContent = "Extract";
      button.addEventListener("click", () => saveBytes(bytes.slice(item.offset, item.end), "portrait-extract-" + (index + 1) + "." + item.ext, item.mime));
      row.append(label, button); extractList.append(row);
    });
  } else {
    const p = document.createElement("p");
    p.className = "hint";
    p.textContent = "No raw PNG/JPG signatures found. Portrait data may be stored inside compressed CDF blocks; this diagnostic build does not yet decode the game's record/index layout.";
    extractList.append(p);
  }
  cdfProgress.textContent = "Diagnostic scan complete. Zlib headers are candidates only; they are not confirmed portrait records. No CDF data was modified.";
});
