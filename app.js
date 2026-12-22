const imageInput = document.getElementById("imageInput");
const replaceInput = document.getElementById("replaceInput");
const canvas = document.getElementById("preview");
const ctx = canvas.getContext("2d");
const emptyState = document.getElementById("emptyState");
const fileInfo = document.getElementById("fileInfo");
const status = document.getElementById("status");
const exportPng = document.getElementById("exportPng");
const exportJpg = document.getElementById("exportJpg");
let currentName = "portrait";
let currentImage = null;

function loadImage(file) {
  if (!file) return;
  if (!["image/png", "image/jpeg"].includes(file.type)) {
    status.textContent = "INVALID FILE";
    return;
  }
  const url = URL.createObjectURL(file);
  const img = new Image();
  img.onload = () => {
    currentImage = img;
    currentName = file.name.replace(/\.(png|jpe?g)$/i, "") || "portrait";
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    const scale = Math.min(canvas.width / img.width, canvas.height / img.height);
    const width = img.width * scale;
    const height = img.height * scale;
    ctx.drawImage(img, (canvas.width - width) / 2, (canvas.height - height) / 2, width, height);
    canvas.hidden = false;
    emptyState.hidden = true;
    fileInfo.textContent = file.name + " · " + img.width + " × " + img.height;
    status.textContent = "IMAGE LOADED";
    exportPng.disabled = false;
    exportJpg.disabled = false;
    URL.revokeObjectURL(url);
  };
  img.onerror = () => {
    status.textContent = "LOAD ERROR";
    URL.revokeObjectURL(url);
  };
  img.src = url;
}

function exportImage(type) {
  if (!currentImage) return;
  const mime = type === "jpg" ? "image/jpeg" : "image/png";
  const link = document.createElement("a");
  link.download = currentName + (type === "jpg" ? ".jpg" : ".png");
  link.href = canvas.toDataURL(mime, type === "jpg" ? 0.95 : undefined);
  link.click();
}
imageInput.addEventListener("change", e => loadImage(e.target.files[0]));
replaceInput.addEventListener("change", e => loadImage(e.target.files[0]));
exportPng.addEventListener("click", () => exportImage("png"));
exportJpg.addEventListener("click", () => exportImage("jpg"));