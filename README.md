# sai2k-portrait-editor
SAI2K Portrait Editor — An NBA 2K20 Mobile portrait editing tool. Open and edit "portrait.cdf", browse player portraits, import and replace PNG/JPG images, and export edited portraits with an easy-to-use interface.


## Cloud AI gateway · Stage 01

This repository is also prepared for deployment on Vercel so the browser app can call a server-side gateway without exposing an API key.

- Serverless health check: `/api/health`
- Provider credential: set `OPENAI_API_KEY` in the hosting provider's server-side environment variables only.
- The GitHub Pages site remains static; the cloud gateway must be deployed separately and its HTTPS base URL entered in the Cloud AI panel.
- The connection check does not upload portrait images or call the image-editing API.
- Do not commit API keys or paste them into the browser UI, GitHub source files, or chat.

Stage 01 only checks gateway availability and whether a server-side provider key is configured. Image editing will be added only after the gateway connection is verified.
