const cdfInput = document.getElementById("cdfInput");
const cdfInfo = document.getElementById("cdfInfo");
const cdfResults = document.getElementById("cdfResults");
const extractList = document.getElementById("extractList");
const cdfProgress = document.getElementById("cdfProgress");
const metadataDownload = document.getElementById("metadataDownload");
const textureDownload = document.getElementById("textureDownload");

function readBE32(bytes, offset) {
  return (((bytes[offset] * 0x1000000) + (bytes[offset+1] << 16) + (bytes[offset+2] << 8) + bytes[offset+3]) >>> 0);
}
function addResult(text) {
  const li = document.createElement("li");
  li.textContent = text;
  cdfResults.append(li);
}
async function inflateZlib(bytes, expectedSize) {
  if (typeof DecompressionStream === "undefined") throw new Error("This browser does not support local zlib decompression.");

  async function decompress(input) {
    const decompressor = new DecompressionStream("deflate");
    const writer = decompressor.writable.getWriter();
    const reader = decompressor.readable.getReader();
    const chunks = [];
    let total = 0;
    const reading = (async () => {
      while (true) {
        const part = await reader.read();
        if (part.done) break;
        chunks.push(part.value);
        total += part.value.length;
      }
    })();
    await writer.write(input);
    await writer.close();
    await reading;
    const output = new Uint8Array(total);
    let offset = 0;
    for (const chunk of chunks) {
      output.set(chunk, offset);
      offset += chunk.length;
    }
    return output;
  }

  // Some CDF records reserve extra zero-filled bytes after the end of the
  // zlib stream. Try the full record first, then only remove trailing zero
  // padding. Never strip non-zero bytes, and accept only the declared size.
  try {
    const full = await decompress(bytes);
    if (full.length !== expectedSize) throw new Error("Unpacked-size mismatch");
    return { data: full, paddingBytes: 0 };
  } catch (fullError) {
    let lastNonZero = bytes.length - 1;
    while (lastNonZero >= 0 && bytes[lastNonZero] === 0) lastNonZero--;
    const trailingZeros = bytes.length - 1 - lastNonZero;
    if (trailingZeros === 0) throw fullError;

    const baseLength = lastNonZero + 1;
    const maxExtraZeros = Math.min(3, trailingZeros);
    let lastError = fullError;
    for (let extraZeros = 0; extraZeros <= maxExtraZeros; extraZeros++) {
      try {
        const candidate = await decompress(bytes.subarray(0, baseLength + extraZeros));
        if (candidate.length !== expectedSize) throw new Error("Unpacked-size mismatch");
        return { data: candidate, paddingBytes: trailingZeros - extraZeros };
      } catch (err) {
        lastError = err;
      }
    }
    throw lastError;
  }
}
function formatCount(n) { return n.toLocaleString(); }
function bytesToBase64(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}

function enableMetadataDownload(file, metadataSamples, bytesLength, scanStatus, failedRecordData = null) {
  if (!metadataDownload) return;
  metadataDownload.disabled = false;
  metadataDownload.textContent = "Download metadata diagnostic JSON";
  metadataDownload.onclick = () => {
    try {
      const report = {
        format: "SAI2K CDF metadata diagnostic",
        fileName: file.name,
        fileSize: bytesLength,
        scanStatus,
        metadataRecordCount: metadataSamples.length,
        note: "Raw 240-byte metadata records only. A partial report may omit records after a scan error. Player-code mapping is not yet established.",
        metadataRecords: metadataSamples,
        failedRecord: failedRecordData
      };
      const blob = new Blob([JSON.stringify(report, null, 2)], { type: "application/json" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = "sai2k-cdf-metadata-diagnostic.json";
      link.style.display = "none";
      document.body.appendChild(link);
      link.click();
      link.remove();
      metadataDownload.textContent = "Download started — check Downloads";
      cdfProgress.textContent += " If no download appears, check your browser's Downloads list and allow downloads for this site.";
      setTimeout(() => URL.revokeObjectURL(url), 60000);
    } catch (err) {
      cdfProgress.textContent = "Download failed: " + err.message + ". Try opening this page in Chrome.";
    }
  };
}

function enableTextureDownload(file, samples) {
  if (!textureDownload) return;
  textureDownload.disabled = samples.length === 0;
  textureDownload.textContent = "Download texture sample diagnostic JSON";
  textureDownload.onclick = () => {
    try {
      const report = {
        format: "SAI2K CDF decompressed texture samples",
        fileName: file.name,
        sampleCount: samples.length,
        note: "Read-only samples from validated decompressed CDF records. These are diagnostic payloads, not decoded PNG images.",
        samples: samples.map(s => ({
          recordIndex: s.recordIndex,
          offset: s.offset,
          recordType: s.recordType,
          unpackedSize: s.unpackedSize,
          base64: bytesToBase64(s.data)
        }))
      };
      const blob = new Blob([JSON.stringify(report)], { type: "application/json" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = "sai2k-cdf-texture-samples.json";
      link.style.display = "none";
      document.body.appendChild(link);
      link.click();
      link.remove();
      textureDownload.textContent = "Download started — check Downloads";
      cdfProgress.textContent += " Texture samples exported; original CDF was not changed.";
      setTimeout(() => URL.revokeObjectURL(url), 60000);
    } catch (err) {
      cdfProgress.textContent = "Texture sample export failed: " + err.message;
    }
  };
}

cdfInput.addEventListener("change", async () => {
  const file = cdfInput.files && cdfInput.files[0];
  if (!file) return;
  cdfInfo.textContent = "Reading " + file.name + "…";
  cdfProgress.textContent = "Parsing CDF record headers and validating compressed records locally. Do not close this page.";
  cdfResults.replaceChildren();
  extractList.replaceChildren();
  if (metadataDownload) {
    metadataDownload.disabled = true;
    metadataDownload.onclick = null;
  }
  if (textureDownload) {
    textureDownload.disabled = true;
    textureDownload.onclick = null;
    textureDownload.textContent = "Download texture sample diagnostic JSON";
  }
  const metadataSamples = [];
  const textureSamples = [];
  const textureSampleTargets = new Map([[87408, 2], [21872, 2]]);
  let scannedBytesLength = file.size;
  let failedRecord = null;

  try {
    const bytes = new Uint8Array(await file.arrayBuffer());
    scannedBytesLength = bytes.length;
    const counts = new Map();
    const sizes = new Map();
    let offset = 0, recordCount = 0, decompressedTotal = 0, zeroPaddingRecords = 0, zeroPaddingBytes = 0;
    let metadataCount = 0, textureCount = 0, paired = 0, failures = 0;
    let previousWasMetadata = false;
    let firstRecords = [];
    while (offset < bytes.length) {
      if (offset + 16 > bytes.length) throw new Error("Incomplete record header at byte " + offset);
      if (bytes[offset] !== 0x5a || bytes[offset+1] !== 0x4c || bytes[offset+2] !== 0x49 || bytes[offset+3] !== 0x42) {
        throw new Error("Unknown signature at byte " + offset + ". Parsing stopped to avoid guessing.");
      }
      const unpackedSize = readBE32(bytes, offset + 4);
      const recordSize = readBE32(bytes, offset + 8);
      const recordType = readBE32(bytes, offset + 12);
      if (recordSize < 17 || offset + recordSize > bytes.length) throw new Error("Invalid record length at byte " + offset);
      const compressed = bytes.slice(offset + 16, offset + recordSize);
      let decoded;
      try {
        const inflated = await inflateZlib(compressed, unpackedSize);
        decoded = inflated.data;
        if (inflated.paddingBytes > 0) {
          zeroPaddingRecords++;
          zeroPaddingBytes += inflated.paddingBytes;
        }
        if (decoded.length !== unpackedSize) throw new Error("Unpacked-size mismatch");
        decompressedTotal += decoded.length;
      } catch (err) {
        failures++;
        failedRecord = {
          decompressionErrorName: err && err.name ? err.name : "UnknownError",
          decompressionErrorMessage: err && err.message ? err.message : String(err),
          decompressionErrorStack: err && err.stack ? String(err.stack).slice(0, 1800) : "",
          recordIndex: recordCount,
          offset,
          recordType,
          unpackedSize,
          recordSize,
          compressedLength: compressed.length,
          headerHex: Array.from(bytes.slice(offset, offset + 16), b => b.toString(16).padStart(2, "0")).join(""),
          compressedBase64: bytesToBase64(compressed)
        };
        throw new Error("Record " + recordCount + " at byte " + offset + " failed validation: " + err.message);
      }
      counts.set(recordType, (counts.get(recordType) || 0) + 1);
      sizes.set(unpackedSize, (sizes.get(unpackedSize) || 0) + 1);
      const isMetadata = unpackedSize === 240;
      const isTexture = unpackedSize === 87408 || unpackedSize === 21872;
      if (isMetadata) {
        metadataCount++;
        metadataSamples.push({
          recordIndex: recordCount,
          offset,
          recordType,
          unpackedSize,
          hex: Array.from(decoded, b => b.toString(16).padStart(2, "0")).join(""),
          ascii: Array.from(decoded, b => (b >= 32 && b <= 126) ? String.fromCharCode(b) : ".").join("")
        });
      }
      if (isTexture) {
        textureCount++;
        const remaining = textureSampleTargets.get(unpackedSize) || 0;
        if (remaining > 0) {
          textureSamples.push({ recordIndex: recordCount, offset, recordType, unpackedSize, data: decoded.slice() });
          textureSampleTargets.set(unpackedSize, remaining - 1);
        }
      }
      if (isMetadata && previousWasMetadata) paired = -999;
      if (isTexture && previousWasMetadata) paired++;
      previousWasMetadata = isMetadata;
      if (firstRecords.length < 8) firstRecords.push({index:recordCount,offset,unpackedSize,recordSize,recordType,kind:isMetadata?"metadata":isTexture?"texture":"unknown"});
      recordCount++;
      offset += recordSize;
      if (recordCount % 200 === 0) cdfProgress.textContent = "Validated " + formatCount(recordCount) + " records…";
    }
    if (offset !== bytes.length) throw new Error("File boundary mismatch.");
    cdfInfo.textContent = file.name + " · " + formatCount(bytes.length) + " bytes";
    addResult("Records parsed and decompressed: " + formatCount(recordCount));
    addResult("Metadata-size records (240 bytes): " + formatCount(metadataCount));
    addResult("Texture-size records (87,408 / 21,872 bytes): " + formatCount(textureCount));
    addResult("Total decompressed data: " + formatCount(decompressedTotal) + " bytes");
    addResult("Zero-padding bytes safely skipped: " + formatCount(zeroPaddingBytes) + " across " + formatCount(zeroPaddingRecords) + " records");
    addResult("Sequential metadata → texture pairs: " + formatCount(paired));
    addResult("Record types: " + Array.from(counts, ([k,v]) => k + " (" + v + ")").join(" · "));
    addResult("Unpacked sizes: " + Array.from(sizes, ([k,v]) => k + " bytes (" + v + ")").join(" · "));
    const sample = document.createElement("div");
    sample.className = "hint";
    sample.textContent = "First records: " + firstRecords.map(x => "#" + x.index + " " + x.kind + " · type " + x.recordType + " · offset " + x.offset).join(" | ");
    extractList.append(sample);
    enableMetadataDownload(file, metadataSamples, bytes.length, "complete", null);
    enableTextureDownload(file, textureSamples);


    cdfProgress.textContent = failures === 0
      ? "CDF scan complete. Building the read-only player-code portrait index…"
      : "Parsing stopped because a record failed validation. No CDF data was modified.";
    if (failures === 0) window.dispatchEvent(new CustomEvent("sai2k:cdf-ready", { detail: { file } }));
  } catch (err) {
    const message = "Parser stopped safely: " + err.message + " No CDF data was modified.";
    cdfProgress.textContent = message;
    addResult("Inspection incomplete: " + err.message);
    enableMetadataDownload(file, metadataSamples, scannedBytesLength, "partial: " + err.message, failedRecord);
    if (textureDownload) { textureDownload.disabled = true; textureDownload.onclick = null; }
    cdfProgress.textContent += metadataSamples.length > 0
      ? " A partial metadata diagnostic is available below."
      : " A diagnostic report with zero metadata records is available below.";
  }
});
