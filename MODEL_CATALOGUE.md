# Offline Model Catalogue — Anamol Jarvis AI

Honest catalog of all **20 evaluated candidate models** in `LocalModelCatalog.kt`. Device compatibility (`Recommended`, `Compatible`, `Limited Performance`, `Not Recommended`, `Unsupported`) is computed dynamically from your device's total RAM and available free storage.

> **Important:** Download sizes and RAM figures are catalog estimates. SHA-256 verification runs against the server's `X-Linked-ETag` header when published.

## Direct One-Tap GGUF Models (10)

| Model | Developer | Params | Quant | Size (MB) | Est. RAM (MB) | Context | Hindi | License |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Qwen3 0.6B | Alibaba Cloud (Qwen) | 0.6B | Q8_0 / Q4_K_M | 639 | 950 | 32k | Basic | Apache 2.0 |
| Qwen3 1.7B | Alibaba Cloud (Qwen) | 1.7B | Q8_0 | 1830 | 2500 | 32k | Good | Apache 2.0 |
| Qwen3 4B | Alibaba Cloud (Qwen) | 4B | Q4_K_M | 2500 | 3800 | 32k | Strong | Apache 2.0 |
| Qwen2.5 0.5B Instruct | Alibaba Cloud (Qwen) | 0.5B | Q4_K_M | 398 | 720 | 32k | Basic | Apache 2.0 |
| Qwen2.5 1.5B Instruct | Alibaba Cloud (Qwen) | 1.5B | Q4_K_M | 986 | 1600 | 32k | Good | Apache 2.0 |
| Qwen2.5 3B Instruct | Alibaba Cloud (Qwen) | 3B | Q4_K_M | 1930 | 2900 | 32k | Good | Qwen Research License |
| SmolLM2 360M Instruct | Hugging Face | 360M | Q4_K_M | 271 | 550 | 8k | Limited | Apache 2.0 |
| SmolLM2 1.7B Instruct | Hugging Face | 1.7B | Q4_K_M | 1056 | 1750 | 8k | Limited | Apache 2.0 |
| TinyLlama 1.1B Chat | TinyLlama Team | 1.1B | Q4_K_M | 669 | 1100 | 2k | Limited | Apache 2.0 |
| DeepSeek-R1-Distill-Qwen 1.5B | DeepSeek | 1.5B | Q4_K_M | 1120 | 1850 | 32k | Good | MIT |

## License-Gated & Conversion / Experimental Candidates (10)

| Model | Developer | Params | Status | License | Notes |
| --- | --- | --- | --- | --- | --- |
| Llama 3.2 1B Instruct | Meta | 1B | License Gated | Llama 3.2 Community | Accept license on Hugging Face |
| Llama 3.2 3B Instruct | Meta | 3B | License Gated | Llama 3.2 Community | Accept license on Hugging Face |
| Gemma 3 1B IT | Google | 1B | License Gated | Gemma Terms of Use | Accept terms on Hugging Face |
| Gemma 3 4B IT | Google | 4B | License Gated | Gemma Terms of Use | Heavy 4B; accept terms first |
| Phi-3.5 Mini Instruct | Microsoft | 3.8B | Needs Conversion | MIT | Import verified Q4_K_M GGUF manually |
| StableLM 2 1.6B Chat | Stability AI | 1.6B | Experimental | Stability AI Non-Commercial | Older 4k context |
| Granite 3.1 1B A400M | IBM | 1B (MoE) | Needs Conversion | Apache 2.0 | Sparse MoE; manual conversion |
| Granite 3.1 2B Instruct | IBM | 2B | Needs Conversion | Apache 2.0 | Manual GGUF conversion |
| OpenELM 1.1B Instruct | Apple | 1.1B | Needs Conversion | Apple Sample Code License | Designed for Apple silicon |
| MobileLLM 1.5B | Meta Research | 1.5B | Experimental | CC-BY-NC 4.0 | Research weights; non-commercial |
