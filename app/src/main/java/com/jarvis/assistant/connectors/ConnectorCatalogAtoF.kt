package com.jarvis.assistant.connectors

/** Built-in catalog manifests for Categories A through F. */
internal object ConnectorCatalogAtoF {

    private fun aiChatAction(path: String, defaultModel: String) = listOf(
        ConnectorAction(
            id = "list_models",
            name = "List available models",
            description = "Fetches model IDs accessible with this credential.",
            method = HttpMethod.GET,
            pathTemplate = "/models",
            scope = ConnectorScope.READ_ONLY,
            sensitive = false,
        ),
        ConnectorAction(
            id = "chat_completion",
            name = "Send chat prompt",
            description = "Sends a prompt directly to the provider chat completions API.",
            method = HttpMethod.POST,
            pathTemplate = path,
            bodyType = BodyType.JSON,
            bodyTemplate = """{"model":"{{model}}","messages":[{"role":"user","content":"{{prompt}}"}]}""",
            responsePath = "choices.0.message.content",
            scope = ConnectorScope.EXECUTE,
            sensitive = false,
            params = listOf(
                ConnectorParam("model", "Model ID", required = true, defaultValue = defaultModel),
                ConnectorParam("prompt", "Prompt", required = true),
            ),
        ),
    )

    private fun gwsOAuth(scopes: List<String>) = OAuthConfig(
        authorizationUrl = "https://accounts.google.com/o/oauth2/v2/auth",
        tokenUrl = "https://oauth2.googleapis.com/token",
        scopes = scopes,
    )

    private fun msOAuth(scopes: List<String>) = OAuthConfig(
        authorizationUrl = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
        tokenUrl = "https://login.microsoftonline.com/common/oauth2/v2.0/token",
        scopes = scopes,
    )

    fun all(): List<ConnectorManifest> = aiPlatforms() + developerCoding() + googleWorkspace() + microsoft() + communication() + productivity()

    private fun aiPlatforms() = listOf(
        ConnectorManifest(
            id = "openrouter", name = "OpenRouter", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Unified gateway to 200+ cloud LLM models.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://openrouter.ai/api/v1",
            healthCheckPath = "/models", actions = aiChatAction("/chat/completions", "openai/gpt-4o-mini"),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "openai", name = "OpenAI", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "GPT, reasoning, embeddings, and audio models.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.openai.com/v1",
            healthCheckPath = "/models", actions = aiChatAction("/chat/completions", "gpt-4o-mini"),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "anthropic", name = "Anthropic Claude", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Claude Messages API for reasoning and coding.",
            authType = AuthType.API_KEY, baseUrl = "https://api.anthropic.com/v1",
            authHeaderName = "x-api-key", authPrefix = "", healthCheckPath = "/models",
            actions = listOf(
                ConnectorAction("list_models", "List Claude models", "List available Claude models.", HttpMethod.GET, "/models", headers = mapOf("anthropic-version" to "2023-06-01")),
                ConnectorAction(
                    "send_message", "Send Claude message", "Run a Messages API request.",
                    HttpMethod.POST, "/messages",
                    headers = mapOf("anthropic-version" to "2023-06-01"),
                    bodyType = BodyType.JSON,
                    bodyTemplate = """{"model":"{{model}}","max_tokens":512,"messages":[{"role":"user","content":"{{prompt}}"}]}""",
                    responsePath = "content.0.text", scope = ConnectorScope.EXECUTE, sensitive = false,
                    params = listOf(ConnectorParam("model", "Model", true, "claude-3-5-sonnet-latest"), ConnectorParam("prompt", "Prompt", true)),
                ),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "gemini", name = "Google Gemini", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Gemini models via OpenAI-compatible or REST endpoint.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            healthCheckPath = "/models", actions = aiChatAction("/chat/completions", "gemini-2.5-flash"),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "deepseek", name = "DeepSeek", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "DeepSeek Chat & Reasoner API.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.deepseek.com/v1",
            healthCheckPath = "/models", actions = aiChatAction("/chat/completions", "deepseek-chat"),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true,
        ),
        ConnectorManifest(
            id = "groq", name = "Groq", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Ultra-low-latency Llama & Mixtral inference.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.groq.com/openai/v1",
            healthCheckPath = "/models", actions = aiChatAction("/chat/completions", "llama-3.3-70b-versatile"),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true,
        ),
        ConnectorManifest(
            id = "huggingface", name = "Hugging Face", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Search Hub models, datasets, and Spaces.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://huggingface.co/api",
            healthCheckPath = "/whoami-v2",
            actions = listOf(
                ConnectorAction("whoami", "Verify HF account", "Inspect authenticated Hugging Face profile.", HttpMethod.GET, "/whoami-v2", responsePath = "name"),
                ConnectorAction("search_models", "Search Hub models", "Search public Hugging Face models.", HttpMethod.GET, "/models", queryParams = mapOf("search" to "{{query}}", "limit" to "8"), params = listOf(ConnectorParam("query", "Search query", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true,
        ),
        ConnectorManifest(
            id = "mistral", name = "Mistral AI", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Mistral & Codestral chat completions.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.mistral.ai/v1",
            healthCheckPath = "/models", actions = aiChatAction("/chat/completions", "mistral-small-latest"),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE),
        ),
        ConnectorManifest(
            id = "cohere", name = "Cohere", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Command R+ chat, search, and rerank.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.cohere.com/v2",
            healthCheckPath = "/models",
            actions = listOf(
                ConnectorAction("list_models", "List Cohere models", "List available Cohere models.", HttpMethod.GET, "/models"),
                ConnectorAction("chat", "Cohere chat", "Generate response with Command model.", HttpMethod.POST, "/chat", bodyType = BodyType.JSON, bodyTemplate = """{"model":"command-r-plus","messages":[{"role":"user","content":"{{prompt}}"}]}""", scope = ConnectorScope.EXECUTE, sensitive = false, params = listOf(ConnectorParam("prompt", "Prompt", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE),
        ),
        ConnectorManifest(
            id = "perplexity", name = "Perplexity", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Web-grounded Sonar search answers.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.perplexity.ai",
            actions = listOf(
                ConnectorAction("sonar_ask", "Ask Sonar", "Search and synthesize live web answer.", HttpMethod.POST, "/chat/completions", bodyType = BodyType.JSON, bodyTemplate = """{"model":"sonar","messages":[{"role":"user","content":"{{query}}"}]}""", responsePath = "choices.0.message.content", scope = ConnectorScope.EXECUTE, sensitive = false, params = listOf(ConnectorParam("query", "Question", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), recommended = true,
        ),
        ConnectorManifest(
            id = "together", name = "Together AI", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Open-source inference cloud.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.together.xyz/v1",
            healthCheckPath = "/models", actions = aiChatAction("/chat/completions", "meta-llama/Llama-3.3-70B-Instruct-Turbo"),
        ),
        ConnectorManifest(
            id = "fireworks", name = "Fireworks AI", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Fast serverless & fine-tuned LLM endpoints.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.fireworks.ai/inference/v1",
            healthCheckPath = "/models", actions = aiChatAction("/chat/completions", "accounts/fireworks/models/llama-v3p3-70b-instruct"),
        ),
        ConnectorManifest(
            id = "replicate", name = "Replicate", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Run hosted open-source ML models and deployments.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.replicate.com/v1",
            healthCheckPath = "/account",
            actions = listOf(
                ConnectorAction("account", "Account status", "Check Replicate account details.", HttpMethod.GET, "/account"),
                ConnectorAction("list_predictions", "Recent predictions", "List recent model runs.", HttpMethod.GET, "/predictions"),
            ),
        ),
        ConnectorManifest(
            id = "stability", name = "Stability AI", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Stable Image and account credit status.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.stability.ai/v1",
            healthCheckPath = "/user/account",
            actions = listOf(ConnectorAction("balance", "Check balance", "Inspect remaining Stability credits.", HttpMethod.GET, "/user/balance")),
        ),
        ConnectorManifest(
            id = "elevenlabs", name = "ElevenLabs", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Voice synthesis library & subscription quota.",
            authType = AuthType.API_KEY, authHeaderName = "xi-api-key", authPrefix = "",
            baseUrl = "https://api.elevenlabs.io/v1", healthCheckPath = "/user",
            actions = listOf(
                ConnectorAction("voices", "List voices", "Fetch available ElevenLabs voices.", HttpMethod.GET, "/voices"),
                ConnectorAction("user", "Subscription quota", "Check character quota and tier.", HttpMethod.GET, "/user/subscription"),
            ),
        ),
        ConnectorManifest(
            id = "ollama_lan", name = "Ollama (Local / LAN)", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Query local Ollama tags and models on localhost or HTTPS LAN.",
            authType = AuthType.NONE, baseUrl = "http://127.0.0.1:11434",
            healthCheckPath = "/api/tags", allowLocalNetwork = true,
            actions = listOf(
                ConnectorAction("tags", "List local models", "Fetch installed Ollama models.", HttpMethod.GET, "/api/tags"),
                ConnectorAction("generate", "Run local prompt", "Generate completion on Ollama.", HttpMethod.POST, "/api/generate", bodyType = BodyType.JSON, bodyTemplate = """{"model":"{{model}}","prompt":"{{prompt}}","stream":false}""", responsePath = "response", scope = ConnectorScope.EXECUTE, sensitive = false, params = listOf(ConnectorParam("model", "Model", true, "qwen2.5:7b"), ConnectorParam("prompt", "Prompt", true))),
            ),
            setupNotes = "For non-localhost LAN servers, configure an HTTPS reverse proxy (Android blocks cleartext LAN traffic).",
        ),
        ConnectorManifest(
            id = "lmstudio_lan", name = "LM Studio (Local / LAN)", category = ConnectorCategory.AI_PLATFORMS,
            tier = ConnectorTier.LIVE, description = "Connect to LM Studio OpenAI-compatible server.",
            authType = AuthType.NONE, baseUrl = "http://127.0.0.1:1234/v1",
            healthCheckPath = "/models", allowLocalNetwork = true,
            actions = aiChatAction("/chat/completions", "local-model"),
            setupNotes = "Use localhost or HTTPS LAN endpoint.",
        ),
    )

    private fun developerCoding() = listOf(
        ConnectorManifest(
            id = "github", name = "GitHub", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Repositories, issues, pull requests, and workflows.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.github.com",
            healthCheckPath = "/user",
            actions = listOf(
                ConnectorAction("list_repos", "List my repositories", "Fetch your latest updated repositories.", HttpMethod.GET, "/user/repos", queryParams = mapOf("sort" to "updated", "per_page" to "10"), headers = mapOf("Accept" to "application/vnd.github+json")),
                ConnectorAction("list_issues", "List repository issues", "Fetch open issues for owner/repo.", HttpMethod.GET, "/repos/{{owner}}/{{repo}}/issues", headers = mapOf("Accept" to "application/vnd.github+json"), params = listOf(ConnectorParam("owner", "Owner", true), ConnectorParam("repo", "Repository", true))),
                ConnectorAction("create_issue", "Create GitHub issue", "Open a new issue in a repository.", HttpMethod.POST, "/repos/{{owner}}/{{repo}}/issues", headers = mapOf("Accept" to "application/vnd.github+json"), bodyType = BodyType.JSON, bodyTemplate = """{"title":"{{title}}","body":"{{body}}"}""", scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("owner", "Owner", true), ConnectorParam("repo", "Repository", true), ConnectorParam("title", "Title", true), ConnectorParam("body", "Description"))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "gitlab", name = "GitLab", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "GitLab projects, merge requests, and CI pipelines.",
            authType = AuthType.API_KEY, authHeaderName = "PRIVATE-TOKEN", authPrefix = "",
            baseUrl = "https://gitlab.com/api/v4", healthCheckPath = "/user",
            actions = listOf(
                ConnectorAction("projects", "List my projects", "List GitLab projects you belong to.", HttpMethod.GET, "/projects", queryParams = mapOf("membership" to "true", "per_page" to "10")),
                ConnectorAction("mrs", "Open merge requests", "List open merge requests created by you.", HttpMethod.GET, "/merge_requests", queryParams = mapOf("state" to "opened")),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), popular = true,
        ),
        ConnectorManifest(
            id = "bitbucket", name = "Bitbucket", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Bitbucket Cloud repositories and pull requests.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.bitbucket.org/2.0",
            healthCheckPath = "/user",
            actions = listOf(
                ConnectorAction("repos", "List workspaces repos", "List repositories for your account.", HttpMethod.GET, "/repositories", queryParams = mapOf("role" to "member")),
            ),
        ),
        ConnectorManifest(
            id = "codeberg", name = "Codeberg", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Forgejo/Gitea open-source repositories and issues.",
            authType = AuthType.BEARER_TOKEN, authPrefix = "token ", baseUrl = "https://codeberg.org/api/v1",
            healthCheckPath = "/user",
            actions = listOf(
                ConnectorAction("repos", "List repositories", "List Codeberg repositories.", HttpMethod.GET, "/user/repos"),
                ConnectorAction("search", "Search repositories", "Search public Codeberg repos.", HttpMethod.GET, "/repos/search", queryParams = mapOf("q" to "{{query}}"), params = listOf(ConnectorParam("query", "Query", true))),
            ),
        ),
        ConnectorManifest(
            id = "sourceforge", name = "SourceForge", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Query public SourceForge project metadata & files.",
            authType = AuthType.NONE, baseUrl = "https://sourceforge.net/rest",
            actions = listOf(
                ConnectorAction("project_info", "Get project metadata", "Inspect public project JSON details.", HttpMethod.GET, "/p/{{project}}", params = listOf(ConnectorParam("project", "Project slug", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY),
        ),
        ConnectorManifest(
            id = "replit", name = "Replit", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.OAUTH_SETUP, description = "Workspace and Repl GraphQL queries (requires session/developer token).",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://replit.com",
            limitationNote = "Requires user-provided Replit GraphQL token; official mobile OAuth is limited.",
        ),
        ConnectorManifest(
            id = "stackblitz", name = "StackBlitz", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.PLANNED, description = "WebContainers online IDE.",
            authType = AuthType.NONE,
            limitationNote = "StackBlitz does not expose a general authenticated user REST API for mobile remote control.",
        ),
        ConnectorManifest(
            id = "vercel", name = "Vercel", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Deployments, projects, and domains.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.vercel.com",
            healthCheckPath = "/v2/user",
            actions = listOf(
                ConnectorAction("projects", "List projects", "List Vercel projects.", HttpMethod.GET, "/v9/projects", responsePath = "projects"),
                ConnectorAction("deployments", "Recent deployments", "List recent deployments.", HttpMethod.GET, "/v6/deployments", queryParams = mapOf("limit" to "10"), responsePath = "deployments"),
            ),
            popular = true,
        ),
        ConnectorManifest(
            id = "netlify", name = "Netlify", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Sites, builds, and deploy hooks.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.netlify.com/api/v1",
            healthCheckPath = "/user",
            actions = listOf(
                ConnectorAction("sites", "List sites", "List your Netlify sites.", HttpMethod.GET, "/sites"),
            ),
        ),
        ConnectorManifest(
            id = "railway", name = "Railway", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Projects and services via Railway GraphQL API.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://backboard.railway.app",
            actions = listOf(
                ConnectorAction("me", "Inspect Railway projects", "Query authenticated user and projects.", HttpMethod.POST, "/graphql/v2", bodyType = BodyType.GRAPHQL, bodyTemplate = """{"query":"{ me { name email projects { edges { node { id name } } } } }"}"""),
            ),
        ),
        ConnectorManifest(
            id = "render", name = "Render", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Web services, databases, and deploys.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.render.com/v1",
            healthCheckPath = "/services",
            actions = listOf(
                ConnectorAction("services", "List Render services", "List active Render services.", HttpMethod.GET, "/services", queryParams = mapOf("limit" to "15")),
            ),
        ),
        ConnectorManifest(
            id = "firebase_mgmt", name = "Firebase", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.OAUTH_SETUP, description = "Firebase projects & web app configurations via Google OAuth.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://firebase.googleapis.com/v1beta1",
            healthCheckPath = "/projects",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/firebase.readonly")),
            actions = listOf(ConnectorAction("list_projects", "List Firebase projects", "List accessible Firebase projects.", HttpMethod.GET, "/projects", responsePath = "results")),
            setupNotes = "Provide your Google Cloud OAuth Android/Desktop Client ID.",
        ),
        ConnectorManifest(
            id = "supabase", name = "Supabase", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Manage Supabase projects or query PostgREST project tables.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.supabase.com/v1",
            healthCheckPath = "/projects",
            actions = listOf(
                ConnectorAction("projects", "List Supabase projects", "List projects in your Supabase org.", HttpMethod.GET, "/projects"),
            ),
            popular = true,
        ),
        ConnectorManifest(
            id = "cloudflare", name = "Cloudflare", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "DNS zones, Workers, and token verification.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.cloudflare.com/client/v4",
            healthCheckPath = "/user/tokens/verify",
            actions = listOf(
                ConnectorAction("zones", "List DNS zones", "Fetch Cloudflare DNS zones.", HttpMethod.GET, "/zones", responsePath = "result"),
                ConnectorAction("verify", "Verify API token", "Confirm Cloudflare API token health.", HttpMethod.GET, "/user/tokens/verify"),
            ),
            popular = true,
        ),
        ConnectorManifest(
            id = "docker_hub", name = "Docker Hub", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Search container images and inspect tags.",
            authType = AuthType.NONE, baseUrl = "https://hub.docker.com/v2",
            actions = listOf(
                ConnectorAction("search", "Search Docker images", "Search public Docker Hub repositories.", HttpMethod.GET, "/search/repositories", queryParams = mapOf("query" to "{{query}}", "page_size" to "10"), responsePath = "results", params = listOf(ConnectorParam("query", "Image query", true))),
            ),
        ),
        ConnectorManifest(
            id = "npm_registry", name = "npm Registry", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Search npm packages and inspect latest versions.",
            authType = AuthType.NONE, baseUrl = "https://registry.npmjs.org",
            actions = listOf(
                ConnectorAction("pkg", "Package details", "Fetch npm package metadata.", HttpMethod.GET, "/{{package}}/latest", params = listOf(ConnectorParam("package", "Package name", true))),
                ConnectorAction("search", "Search npm", "Search npm packages.", HttpMethod.GET, "/-/v1/search", queryParams = mapOf("text" to "{{query}}", "size" to "8"), responsePath = "objects", params = listOf(ConnectorParam("query", "Query", true))),
            ),
        ),
        ConnectorManifest(
            id = "pypi", name = "PyPI", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Inspect Python packages and release notes.",
            authType = AuthType.NONE, baseUrl = "https://pypi.org/pypi",
            actions = listOf(
                ConnectorAction("pkg", "Python package info", "Fetch JSON metadata for a PyPI package.", HttpMethod.GET, "/{{package}}/json", responsePath = "info", params = listOf(ConnectorParam("package", "Package name", true))),
            ),
        ),
        ConnectorManifest(
            id = "sentry", name = "Sentry", category = ConnectorCategory.DEVELOPER_CODING,
            tier = ConnectorTier.LIVE, description = "Inspect crash issues and organizations.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://sentry.io/api/0",
            healthCheckPath = "/organizations/",
            actions = listOf(ConnectorAction("orgs", "List organizations", "List Sentry organizations.", HttpMethod.GET, "/organizations/")),
        ),
    )

    private fun googleWorkspace() = listOf(
        ConnectorManifest(
            id = "gmail", name = "Gmail", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read unread mail, search inbox, and draft messages.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://gmail.googleapis.com/gmail/v1",
            healthCheckPath = "/users/me/profile",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/gmail.readonly", "https://www.googleapis.com/auth/gmail.compose")),
            actions = listOf(
                ConnectorAction("unread", "List unread emails", "Fetch unread inbox message IDs.", HttpMethod.GET, "/users/me/messages", queryParams = mapOf("q" to "is:unread", "maxResults" to "10"), responsePath = "messages"),
                ConnectorAction("read_msg", "Read email detail", "Fetch subject and snippet for a Gmail message ID.", HttpMethod.GET, "/users/me/messages/{{messageId}}", queryParams = mapOf("format" to "metadata"), params = listOf(ConnectorParam("messageId", "Message ID", true))),
                ConnectorAction("search", "Search Gmail", "Search inbox by Gmail query.", HttpMethod.GET, "/users/me/messages", queryParams = mapOf("q" to "{{query}}", "maxResults" to "10"), params = listOf(ConnectorParam("query", "Search query", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING), popular = true, recommended = true,
            setupNotes = "Requires your Google Cloud OAuth 2.0 Client ID (Android/Installed app).",
        ),
        ConnectorManifest(
            id = "google_drive", name = "Google Drive", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Search files and create Drive folders.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://www.googleapis.com/drive/v3",
            healthCheckPath = "/about?fields=user",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/drive.file", "https://www.googleapis.com/auth/drive.metadata.readonly")),
            actions = listOf(
                ConnectorAction("list_files", "List recent Drive files", "List 10 recently modified Drive files.", HttpMethod.GET, "/files", queryParams = mapOf("pageSize" to "10", "fields" to "files(id,name,mimeType,modifiedTime)"), responsePath = "files"),
                ConnectorAction("create_folder", "Create Drive folder", "Create a new folder in Google Drive.", HttpMethod.POST, "/files", bodyType = BodyType.JSON, bodyTemplate = """{"name":"{{folderName}}","mimeType":"application/vnd.google-apps.folder"}""", scope = ConnectorScope.FILE, sensitive = true, params = listOf(ConnectorParam("folderName", "Folder name", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.FILE), popular = true, recommended = true,
            setupNotes = "Requires your Google Cloud OAuth 2.0 Client ID.",
        ),
        ConnectorManifest(
            id = "google_docs", name = "Google Docs", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read and create Google Docs documents.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://docs.googleapis.com/v1",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/documents")),
            actions = listOf(
                ConnectorAction("get_doc", "Read Google Doc", "Fetch document title and body structure.", HttpMethod.GET, "/documents/{{docId}}", params = listOf(ConnectorParam("docId", "Document ID", true))),
                ConnectorAction("create_doc", "Create Google Doc", "Create a blank titled document.", HttpMethod.POST, "/documents", bodyType = BodyType.JSON, bodyTemplate = """{"title":"{{title}}"}""", scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("title", "Document title", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE),
        ),
        ConnectorManifest(
            id = "google_sheets", name = "Google Sheets", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read ranges and append rows to spreadsheets.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://sheets.googleapis.com/v4",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/spreadsheets")),
            actions = listOf(
                ConnectorAction("read_range", "Read sheet range", "Read values from A1 range.", HttpMethod.GET, "/spreadsheets/{{spreadsheetId}}/values/{{range}}", params = listOf(ConnectorParam("spreadsheetId", "Spreadsheet ID", true), ConnectorParam("range", "Range (e.g. Sheet1!A1:D10)", true, "Sheet1!A1:D10"))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE),
        ),
        ConnectorManifest(
            id = "google_calendar", name = "Google Calendar", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "List upcoming events and create calendar reminders.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://www.googleapis.com/calendar/v3",
            healthCheckPath = "/users/me/calendarList?maxResults=1",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/calendar.events")),
            actions = listOf(
                ConnectorAction("upcoming", "Upcoming events", "Fetch next 10 calendar events.", HttpMethod.GET, "/calendars/primary/events", queryParams = mapOf("maxResults" to "10", "singleEvents" to "true", "orderBy" to "startTime"), responsePath = "items"),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "google_contacts", name = "Google Contacts", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Search Google People directory & contacts.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://people.googleapis.com/v1",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/contacts.readonly")),
            actions = listOf(
                ConnectorAction("search", "Search contacts", "Search contacts by name or email.", HttpMethod.GET, "/people:searchContacts", queryParams = mapOf("query" to "{{query}}", "readMask" to "names,emailAddresses,phoneNumbers"), params = listOf(ConnectorParam("query", "Name/Email", true))),
            ),
        ),
        ConnectorManifest(
            id = "google_tasks", name = "Google Tasks", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read task lists and create tasks.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://tasks.googleapis.com/tasks/v1",
            healthCheckPath = "/users/@me/lists",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/tasks")),
            actions = listOf(
                ConnectorAction("lists", "Task lists", "Fetch your Google Task lists.", HttpMethod.GET, "/users/@me/lists", responsePath = "items"),
                ConnectorAction("add_task", "Add task", "Create a task in @default list.", HttpMethod.POST, "/lists/@default/tasks", bodyType = BodyType.JSON, bodyTemplate = """{"title":"{{title}}"}""", scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("title", "Task title", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE),
        ),
        ConnectorManifest(
            id = "google_keep", name = "Google Keep", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.PLANNED, description = "Google Keep notes integration.",
            authType = AuthType.OAUTH2_PKCE,
            limitationNote = "Google Keep API is restricted to Workspace Enterprise Service Accounts with domain-wide delegation; unavailable for standard consumer OAuth.",
        ),
        ConnectorManifest(
            id = "google_classroom", name = "Google Classroom", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "List courses and coursework.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://classroom.googleapis.com/v1",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/classroom.courses.readonly")),
            actions = listOf(ConnectorAction("courses", "List courses", "List enrolled or taught courses.", HttpMethod.GET, "/courses", responsePath = "courses")),
        ),
        ConnectorManifest(
            id = "google_forms", name = "Google Forms", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read Google Form structure and responses.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://forms.googleapis.com/v1",
            oauthConfig = gwsOAuth(listOf("https://www.googleapis.com/auth/forms.responses.readonly")),
            actions = listOf(ConnectorAction("responses", "List form responses", "Fetch responses for a Form ID.", HttpMethod.GET, "/forms/{{formId}}/responses", params = listOf(ConnectorParam("formId", "Form ID", true)))),
        ),
        ConnectorManifest(
            id = "youtube_data", name = "YouTube Data v3", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.LIVE, description = "Search YouTube videos and channels with Data API key.",
            authType = AuthType.API_KEY, baseUrl = "https://www.googleapis.com/youtube/v3",
            apiKeyQueryParam = "key",
            actions = listOf(
                ConnectorAction("search", "Search YouTube videos", "Search videos via YouTube Data v3.", HttpMethod.GET, "/search", queryParams = mapOf("part" to "snippet", "type" to "video", "maxResults" to "8", "q" to "{{query}}"), responsePath = "items", params = listOf(ConnectorParam("query", "Search query", true))),
            ),
            popular = true,
        ),
        ConnectorManifest(
            id = "google_maps", name = "Google Maps Places", category = ConnectorCategory.GOOGLE_WORKSPACE,
            tier = ConnectorTier.LIVE, description = "Geocode addresses and search places via Maps API Key.",
            authType = AuthType.API_KEY, baseUrl = "https://maps.googleapis.com/maps/api",
            apiKeyQueryParam = "key",
            actions = listOf(
                ConnectorAction("geocode", "Geocode place", "Convert place/address into coordinates.", HttpMethod.GET, "/geocode/json", queryParams = mapOf("address" to "{{address}}"), responsePath = "results", params = listOf(ConnectorParam("address", "Address or place", true))),
            ),
        ),
    )

    private fun microsoft() = listOf(
        ConnectorManifest(
            id = "ms_outlook", name = "Outlook Mail", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read inbox and send emails via Microsoft Graph.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://graph.microsoft.com/v1.0",
            healthCheckPath = "/me", oauthConfig = msOAuth(listOf("Mail.Read", "Mail.Send", "offline_access")),
            actions = listOf(
                ConnectorAction("inbox", "Recent Outlook mail", "Fetch top 10 inbox messages.", HttpMethod.GET, "/me/messages", queryParams = mapOf("\$top" to "10", "\$select" to "subject,from,receivedDateTime,isRead"), responsePath = "value"),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING), popular = true,
        ),
        ConnectorManifest(
            id = "ms_onedrive", name = "OneDrive", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Browse OneDrive folders and search files.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://graph.microsoft.com/v1.0",
            healthCheckPath = "/me/drive", oauthConfig = msOAuth(listOf("Files.ReadWrite", "offline_access")),
            actions = listOf(
                ConnectorAction("root", "List OneDrive files", "List root folder children.", HttpMethod.GET, "/me/drive/root/children", responsePath = "value"),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.FILE),
        ),
        ConnectorManifest(
            id = "ms_word_graph", name = "Microsoft Word (Graph)", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Locate and inspect Word .docx files in OneDrive.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://graph.microsoft.com/v1.0",
            oauthConfig = msOAuth(listOf("Files.Read", "offline_access")),
            actions = listOf(ConnectorAction("search_docs", "Find Word docs", "Search .docx files on OneDrive.", HttpMethod.GET, "/me/drive/root/search(q='.docx')", responsePath = "value")),
        ),
        ConnectorManifest(
            id = "ms_excel_graph", name = "Excel Online (Graph)", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read worksheets and tables in Excel workbooks.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://graph.microsoft.com/v1.0",
            oauthConfig = msOAuth(listOf("Files.ReadWrite", "offline_access")),
            actions = listOf(ConnectorAction("worksheets", "List worksheets", "List worksheets in a drive item.", HttpMethod.GET, "/me/drive/items/{{itemId}}/workbook/worksheets", responsePath = "value", params = listOf(ConnectorParam("itemId", "OneDrive File ID", true)))),
        ),
        ConnectorManifest(
            id = "ms_todo", name = "Microsoft To Do", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.OAUTH_SETUP, description = "View lists and add tasks to Microsoft To Do.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://graph.microsoft.com/v1.0",
            oauthConfig = msOAuth(listOf("Tasks.ReadWrite", "offline_access")),
            actions = listOf(ConnectorAction("lists", "To Do lists", "Fetch Microsoft To Do task lists.", HttpMethod.GET, "/me/todo/lists", responsePath = "value")),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE),
        ),
        ConnectorManifest(
            id = "ms_teams", name = "Microsoft Teams", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read joined teams & channels via Graph (or use Incoming Webhook).",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://graph.microsoft.com/v1.0",
            oauthConfig = msOAuth(listOf("Team.ReadBasic.All", "ChannelMessage.Send")),
            actions = listOf(ConnectorAction("teams", "Joined teams", "List your joined Microsoft Teams.", HttpMethod.GET, "/me/joinedTeams", responsePath = "value")),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING),
        ),
        ConnectorManifest(
            id = "ms_sharepoint", name = "SharePoint", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Search SharePoint sites and document libraries.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://graph.microsoft.com/v1.0",
            oauthConfig = msOAuth(listOf("Sites.Read.All")),
            actions = listOf(ConnectorAction("sites", "Search sites", "Search accessible SharePoint sites.", HttpMethod.GET, "/sites", queryParams = mapOf("search" to "{{query}}"), responsePath = "value", params = listOf(ConnectorParam("query", "Site query", true, "*")))),
        ),
        ConnectorManifest(
            id = "ms_calendar", name = "Outlook Calendar", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Inspect upcoming Outlook calendar events.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://graph.microsoft.com/v1.0",
            oauthConfig = msOAuth(listOf("Calendars.ReadWrite")),
            actions = listOf(ConnectorAction("events", "List events", "List upcoming Outlook events.", HttpMethod.GET, "/me/events", queryParams = mapOf("\$top" to "10"), responsePath = "value")),
        ),
        ConnectorManifest(
            id = "azure_openai", name = "Azure OpenAI", category = ConnectorCategory.MICROSOFT_ECOSYSTEM,
            tier = ConnectorTier.LIVE, description = "Enterprise Azure OpenAI deployment chat completions.",
            authType = AuthType.API_KEY, authHeaderName = "api-key", authPrefix = "",
            baseUrl = "https://YOUR_RESOURCE.openai.azure.com",
            actions = listOf(ConnectorAction("chat", "Chat completion", "Invoke Azure OpenAI deployment.", HttpMethod.POST, "/openai/deployments/{{deployment}}/chat/completions", queryParams = mapOf("api-version" to "2024-06-01"), bodyType = BodyType.JSON, bodyTemplate = """{"messages":[{"role":"user","content":"{{prompt}}"}]}""", scope = ConnectorScope.EXECUTE, sensitive = false, params = listOf(ConnectorParam("deployment", "Deployment name", true), ConnectorParam("prompt", "Prompt", true)))),
            setupNotes = "Set Base URL override to your Azure OpenAI resource endpoint.",
        ),
    )

    private fun communication() = listOf(
        ConnectorManifest(
            id = "telegram_bot", name = "Telegram Bot", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.LIVE, description = "Send messages, fetch updates, and manage bots via Bot Token.",
            authType = AuthType.BOT_TOKEN, baseUrl = "https://api.telegram.org",
            actions = listOf(
                ConnectorAction("get_me", "Bot profile", "Verify Telegram bot token.", HttpMethod.GET, "/bot{{token}}/getMe", responsePath = "result"),
                ConnectorAction("get_updates", "Recent messages", "Read latest bot messages/updates.", HttpMethod.GET, "/bot{{token}}/getUpdates", queryParams = mapOf("limit" to "10"), responsePath = "result"),
                ConnectorAction("send_message", "Send Telegram message", "Send text message to a chat_id.", HttpMethod.POST, "/bot{{token}}/sendMessage", bodyType = BodyType.JSON, bodyTemplate = """{"chat_id":"{{chatId}}","text":"{{text}}"}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("chatId", "Chat ID", true), ConnectorParam("text", "Message text", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING), popular = true, recommended = true,
            setupNotes = "Create a bot via @BotFather and paste the bot token. Use path {{token}} support.",
        ),
        ConnectorManifest(
            id = "discord", name = "Discord", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.LIVE, description = "Post messages and inspect servers/channels via Bot Token.",
            authType = AuthType.BOT_TOKEN, authHeaderName = "Authorization", authPrefix = "Bot ",
            baseUrl = "https://discord.com/api/v10", healthCheckPath = "/users/@me",
            actions = listOf(
                ConnectorAction("guilds", "List servers", "Fetch Discord guilds the bot belongs to.", HttpMethod.GET, "/users/@me/guilds"),
                ConnectorAction("send_channel", "Send channel message", "Post a message into a Discord channel.", HttpMethod.POST, "/channels/{{channelId}}/messages", bodyType = BodyType.JSON, bodyTemplate = """{"content":"{{content}}"}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("channelId", "Channel ID", true), ConnectorParam("content", "Message", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING), popular = true,
        ),
        ConnectorManifest(
            id = "slack", name = "Slack", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.LIVE, description = "List Slack channels and post updates via Bot Token.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://slack.com/api",
            healthCheckPath = "/auth.test",
            actions = listOf(
                ConnectorAction("channels", "List channels", "Fetch public workspace channels.", HttpMethod.GET, "/conversations.list", queryParams = mapOf("limit" to "20"), responsePath = "channels"),
                ConnectorAction("post_message", "Post Slack message", "Send message to channel ID.", HttpMethod.POST, "/chat.postMessage", bodyType = BodyType.JSON, bodyTemplate = """{"channel":"{{channel}}","text":"{{text}}"}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("channel", "Channel ID", true), ConnectorParam("text", "Message", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING), popular = true,
        ),
        ConnectorManifest(
            id = "whatsapp_cloud", name = "WhatsApp Business Cloud", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.OAUTH_SETUP, description = "Official Meta Cloud API template messaging.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://graph.facebook.com/v20.0",
            actions = listOf(
                ConnectorAction("send_template", "Send approved template", "Send pre-approved Meta template message.", HttpMethod.POST, "/{{phoneNumberId}}/messages", bodyType = BodyType.JSON, bodyTemplate = """{"messaging_product":"whatsapp","to":"{{to}}","type":"template","template":{"name":"{{template}}","language":{"code":"en_US"}}}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("phoneNumberId", "Phone Number ID", true), ConnectorParam("to", "Recipient phone", true), ConnectorParam("template", "Approved template name", true, "hello_world"))),
            ),
            scopes = listOf(ConnectorScope.MESSAGING),
            limitationNote = "Meta policy enforces a 24h customer-reply window and requires pre-approved templates for outbound notifications. Personal WhatsApp accounts do not offer a public API.",
        ),
        ConnectorManifest(
            id = "signal_planned", name = "Signal Messenger", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.PLANNED, description = "Privacy-first encrypted messenger.",
            authType = AuthType.NONE,
            limitationNote = "Signal provides no official hosted bot or public REST API due to its end-to-end encryption model.",
        ),
        ConnectorManifest(
            id = "twitter_x", name = "X (Twitter)", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.OAUTH_SETUP, description = "Read profile/posts or publish tweets via OAuth 2.0 PKCE.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.x.com/2",
            healthCheckPath = "/users/me",
            oauthConfig = OAuthConfig("https://twitter.com/i/oauth2/authorize", "https://api.x.com/2/oauth2/token", listOf("tweet.read", "users.read", "tweet.write", "offline.access")),
            actions = listOf(
                ConnectorAction("me", "My X profile", "Fetch authenticated X user profile.", HttpMethod.GET, "/users/me", responsePath = "data"),
                ConnectorAction("post_tweet", "Publish post", "Publish a post on X.", HttpMethod.POST, "/tweets", bodyType = BodyType.JSON, bodyTemplate = """{"text":"{{text}}"}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("text", "Post text", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING),
        ),
        ConnectorManifest(
            id = "instagram_graph", name = "Instagram Graph", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.OAUTH_SETUP, description = "Business/Creator account insights and media list.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://graph.facebook.com/v20.0",
            limitationNote = "Supports Meta Business/Creator accounts connected to a Facebook Page token.",
        ),
        ConnectorManifest(
            id = "linkedin", name = "LinkedIn", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.OAUTH_SETUP, description = "Profile and share updates via LinkedIn OAuth 2.0.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.linkedin.com/v2",
            healthCheckPath = "/userinfo",
            oauthConfig = OAuthConfig("https://www.linkedin.com/oauth/v2/authorization", "https://www.linkedin.com/oauth/v2/accessToken", listOf("openid", "profile", "w_member_social")),
            actions = listOf(ConnectorAction("me", "LinkedIn profile", "Fetch authenticated OpenID profile.", HttpMethod.GET, "/userinfo")),
        ),
        ConnectorManifest(
            id = "reddit_api", name = "Reddit", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.LIVE, description = "Browse hot/top subreddit posts via Reddit public JSON.",
            authType = AuthType.NONE, baseUrl = "https://www.reddit.com",
            actions = listOf(
                ConnectorAction("hot_posts", "Subreddit hot posts", "Fetch top 10 hot posts from a subreddit.", HttpMethod.GET, "/r/{{subreddit}}/hot.json", queryParams = mapOf("limit" to "10"), responsePath = "data.children", params = listOf(ConnectorParam("subreddit", "Subreddit", true, "programming"))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY),
        ),
        ConnectorManifest(
            id = "threads_meta", name = "Threads", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.OAUTH_SETUP, description = "Publish and read Threads posts via Meta Threads API.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://graph.threads.net/v1.0",
            healthCheckPath = "/me?fields=id,username",
            actions = listOf(ConnectorAction("me", "Threads profile", "Fetch connected Threads username.", HttpMethod.GET, "/me", queryParams = mapOf("fields" to "id,username,name"))),
        ),
        ConnectorManifest(
            id = "mastodon", name = "Mastodon", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.LIVE, description = "Read timelines and publish statuses on your Mastodon instance.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://mastodon.social/api/v1",
            healthCheckPath = "/accounts/verify_credentials",
            actions = listOf(
                ConnectorAction("home_timeline", "Home timeline", "Fetch latest home timeline statuses.", HttpMethod.GET, "/timelines/home", queryParams = mapOf("limit" to "10")),
                ConnectorAction("post_status", "Post status", "Publish a Mastodon status.", HttpMethod.POST, "/statuses", bodyType = BodyType.JSON, bodyTemplate = """{"status":"{{status}}"}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("status", "Status text", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING),
        ),
        ConnectorManifest(
            id = "pushover", name = "Pushover", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.LIVE, description = "Send instant push alerts to devices.",
            authType = AuthType.API_KEY, baseUrl = "https://api.pushover.net/1",
            actions = listOf(
                ConnectorAction("notify", "Send push alert", "Send alert via Pushover app token & user key.", HttpMethod.POST, "/messages.json", bodyType = BodyType.JSON, bodyTemplate = """{"token":"{{token}}","user":"{{userKey}}","message":"{{message}}"}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("userKey", "User Key", true), ConnectorParam("message", "Alert text", true))),
            ),
            scopes = listOf(ConnectorScope.MESSAGING),
        ),
        ConnectorManifest(
            id = "twilio_sms", name = "Twilio", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.LIVE, description = "Send programmable SMS or check recent messages via Basic Auth.",
            authType = AuthType.BASIC_AUTH, baseUrl = "https://api.twilio.com/2010-04-01",
            actions = listOf(
                ConnectorAction("list_messages", "Recent SMS logs", "List recent messages in Twilio account.", HttpMethod.GET, "/Accounts/{{accountSid}}/Messages.json", queryParams = mapOf("PageSize" to "10"), responsePath = "messages", params = listOf(ConnectorParam("accountSid", "Account SID", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING),
        ),
        ConnectorManifest(
            id = "resend_mail", name = "Resend", category = ConnectorCategory.COMMUNICATION_SOCIAL,
            tier = ConnectorTier.LIVE, description = "Send transactional emails via modern REST API.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.resend.com",
            healthCheckPath = "/domains",
            actions = listOf(
                ConnectorAction("domains", "List verified domains", "Check Resend sender domains.", HttpMethod.GET, "/domains", responsePath = "data"),
                ConnectorAction("send_email", "Send email", "Send an email from a verified domain.", HttpMethod.POST, "/emails", bodyType = BodyType.JSON, bodyTemplate = """{"from":"{{from}}","to":["{{to}}"],"subject":"{{subject}}","text":"{{body}}"}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("from", "From email", true), ConnectorParam("to", "To email", true), ConnectorParam("subject", "Subject", true), ConnectorParam("body", "Body", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.MESSAGING),
        ),
    )

    private fun productivity() = listOf(
        ConnectorManifest(
            id = "notion", name = "Notion", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Search pages/databases and append task entries.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.notion.com/v1",
            healthCheckPath = "/users/me",
            actions = listOf(
                ConnectorAction("search", "Search Notion workspace", "Search pages and databases.", HttpMethod.POST, "/search", headers = mapOf("Notion-Version" to "2022-06-28"), bodyType = BodyType.JSON, bodyTemplate = """{"query":"{{query}}","page_size":10}""", responsePath = "results", params = listOf(ConnectorParam("query", "Search query", false, ""))),
                ConnectorAction("create_task_page", "Create Notion database item", "Create a new page inside a Notion database.", HttpMethod.POST, "/pages", headers = mapOf("Notion-Version" to "2022-06-28"), bodyType = BodyType.JSON, bodyTemplate = """{"parent":{"database_id":"{{databaseId}}"},"properties":{"Name":{"title":[{"text":{"content":"{{title}}"}}]}}}""", scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("databaseId", "Database ID", true), ConnectorParam("title", "Task / Page title", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "obsidian_rest", name = "Obsidian (Local REST)", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Connect to Obsidian Local REST API plugin on loopback/HTTPS.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://127.0.0.1:27124",
            healthCheckPath = "/", allowLocalNetwork = true,
            actions = listOf(
                ConnectorAction("list_vault", "List vault files", "List markdown files in vault root.", HttpMethod.GET, "/vault/"),
                ConnectorAction("append_daily", "Append to active note", "Append text to a vault markdown file.", HttpMethod.POST, "/vault/{{path}}", bodyType = BodyType.JSON, bodyTemplate = """{{content}}""", scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("path", "Note path", true, "Inbox.md"), ConnectorParam("content", "Markdown content", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), recentlyAdded = true,
        ),
        ConnectorManifest(
            id = "evernote", name = "Evernote", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Notebook sync (requires OAuth 1.0a legacy app key).",
            authType = AuthType.OAUTH2_PKCE,
            limitationNote = "Evernote relies on legacy OAuth 1.0a Thrift transport; custom webhook/email bridge recommended.",
        ),
        ConnectorManifest(
            id = "todoist", name = "Todoist", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Read active tasks and add reminders to Todoist.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.todoist.com/rest/v2",
            healthCheckPath = "/projects",
            actions = listOf(
                ConnectorAction("tasks", "List active tasks", "Fetch open Todoist tasks.", HttpMethod.GET, "/tasks"),
                ConnectorAction("add_task", "Add Todoist task", "Create a new task in Todoist.", HttpMethod.POST, "/tasks", bodyType = BodyType.JSON, bodyTemplate = """{"content":"{{content}}","due_string":"{{due}}"}""", scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("content", "Task content", true), ConnectorParam("due", "Due string", false, "today"))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "ticktick", name = "TickTick", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Manage tasks and projects via TickTick Open API.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.ticktick.com/open/v1",
            oauthConfig = OAuthConfig("https://ticktick.com/oauth/authorize", "https://ticktick.com/oauth/token", listOf("tasks:read", "tasks:write")),
            actions = listOf(ConnectorAction("projects", "List projects", "Fetch TickTick task projects.", HttpMethod.GET, "/project")),
        ),
        ConnectorManifest(
            id = "clickup", name = "ClickUp", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Workspaces, lists, and tasks via ClickUp API token.",
            authType = AuthType.API_KEY, authHeaderName = "Authorization", authPrefix = "",
            baseUrl = "https://api.clickup.com/api/v2", healthCheckPath = "/user",
            actions = listOf(
                ConnectorAction("teams", "List workspaces", "List ClickUp teams/workspaces.", HttpMethod.GET, "/team", responsePath = "teams"),
                ConnectorAction("create_task", "Create ClickUp task", "Add task to a ClickUp List ID.", HttpMethod.POST, "/list/{{listId}}/task", bodyType = BodyType.JSON, bodyTemplate = """{"name":"{{name}}","description":"{{description}}"}""", scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("listId", "List ID", true), ConnectorParam("name", "Task name", true), ConnectorParam("description", "Description"))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE),
        ),
        ConnectorManifest(
            id = "trello", name = "Trello", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Boards, lists, and cards via Trello Key & Token.",
            authType = AuthType.API_KEY, apiKeyQueryParam = "key", baseUrl = "https://api.trello.com/1",
            healthCheckPath = "/members/me",
            actions = listOf(
                ConnectorAction("boards", "List Trello boards", "Fetch your open Trello boards.", HttpMethod.GET, "/members/me/boards", queryParams = mapOf("token" to "{{secondarySecret}}", "fields" to "name,url")),
                ConnectorAction("create_card", "Create Trello card", "Add a card to a Trello List ID.", HttpMethod.POST, "/cards", queryParams = mapOf("token" to "{{secondarySecret}}", "idList" to "{{listId}}", "name" to "{{name}}", "desc" to "{{desc}}"), scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("listId", "List ID", true), ConnectorParam("name", "Card title", true), ConnectorParam("desc", "Description"))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), popular = true,
            setupNotes = "Enter Trello API Key as Primary Credential and API Token as Secondary Secret.",
        ),
        ConnectorManifest(
            id = "asana", name = "Asana", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Projects and tasks via Personal Access Token.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://app.asana.com/api/1.0",
            healthCheckPath = "/users/me",
            actions = listOf(
                ConnectorAction("workspaces", "List workspaces", "List Asana workspaces.", HttpMethod.GET, "/workspaces", responsePath = "data"),
                ConnectorAction("create_task", "Create Asana task", "Create task in workspace.", HttpMethod.POST, "/tasks", bodyType = BodyType.JSON, bodyTemplate = """{"data":{"workspace":"{{workspaceId}}","name":"{{name}}"}}""", scope = ConnectorScope.WRITE, sensitive = true, params = listOf(ConnectorParam("workspaceId", "Workspace GID", true), ConnectorParam("name", "Task name", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE),
        ),
        ConnectorManifest(
            id = "linear", name = "Linear", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Engineering issues and cycles via Linear GraphQL API.",
            authType = AuthType.API_KEY, authHeaderName = "Authorization", authPrefix = "",
            baseUrl = "https://api.linear.app",
            actions = listOf(
                ConnectorAction("issues", "My assigned issues", "Fetch active issues assigned to you.", HttpMethod.POST, "/graphql", bodyType = BodyType.GRAPHQL, bodyTemplate = """{"query":"{ viewer { assignedIssues(first: 10) { nodes { identifier title state { name } } } } }"}""", responsePath = "data.viewer.assignedIssues.nodes"),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), popular = true,
        ),
        ConnectorManifest(
            id = "jira", name = "Jira Cloud", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Search Jira issues and projects via Email + API Token.",
            authType = AuthType.BASIC_AUTH, baseUrl = "https://YOUR_DOMAIN.atlassian.net/rest/api/3",
            healthCheckPath = "/myself",
            actions = listOf(
                ConnectorAction("search", "Search Jira issues (JQL)", "Search assigned or recent Jira issues.", HttpMethod.GET, "/search", queryParams = mapOf("jql" to "{{jql}}", "maxResults" to "10"), responsePath = "issues", params = listOf(ConnectorParam("jql", "JQL Query", true, "assignee = currentUser() ORDER BY updated DESC"))),
            ),
            setupNotes = "Set Base URL to your Atlassian site URL and use email + API token for Basic Auth.",
        ),
        ConnectorManifest(
            id = "monday", name = "Monday.com", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Query boards and items via Monday GraphQL API.",
            authType = AuthType.API_KEY, authHeaderName = "Authorization", authPrefix = "",
            baseUrl = "https://api.monday.com/v2",
            actions = listOf(
                ConnectorAction("boards", "List Monday boards", "Fetch top 10 boards.", HttpMethod.POST, "", bodyType = BodyType.GRAPHQL, bodyTemplate = """{"query":"{ boards(limit: 10) { id name } }"}""", responsePath = "data.boards"),
            ),
        ),
        ConnectorManifest(
            id = "airtable", name = "Airtable", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "List bases and query/append table records.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.airtable.com/v0",
            healthCheckPath = "/meta/bases",
            actions = listOf(
                ConnectorAction("bases", "List Airtable bases", "Fetch accessible bases.", HttpMethod.GET, "/meta/bases", responsePath = "bases"),
                ConnectorAction("list_records", "Read table records", "List up to 15 records from a table.", HttpMethod.GET, "/{{baseId}}/{{table}}", queryParams = mapOf("maxRecords" to "15"), responsePath = "records", params = listOf(ConnectorParam("baseId", "Base ID", true), ConnectorParam("table", "Table name/ID", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.WRITE), popular = true,
        ),
        ConnectorManifest(
            id = "basecamp", name = "Basecamp", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.OAUTH_SETUP, description = "Projects and to-dos via Basecamp 4 OAuth.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://3.basecampapi.com",
            oauthConfig = OAuthConfig("https://launchpad.37signals.com/authorization/new?type=web_server", "https://launchpad.37signals.com/authorization/token", emptyList()),
        ),
        ConnectorManifest(
            id = "coda", name = "Coda", category = ConnectorCategory.PRODUCTIVITY_PM,
            tier = ConnectorTier.LIVE, description = "Read docs and insert rows into Coda tables.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://coda.io/apis/v1",
            healthCheckPath = "/docs",
            actions = listOf(
                ConnectorAction("docs", "List Coda docs", "Fetch your Coda documents.", HttpMethod.GET, "/docs", responsePath = "items"),
            ),
        ),
    )
}
