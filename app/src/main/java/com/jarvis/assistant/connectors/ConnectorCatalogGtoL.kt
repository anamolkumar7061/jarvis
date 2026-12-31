package com.jarvis.assistant.connectors

/** Built-in catalog manifests for Categories G through L. */
internal object ConnectorCatalogGtoL {

    fun all(): List<ConnectorManifest> = storage() + designMedia() + automationInfra() + financeCommerce() + researchKnowledge() + customDeveloper()

    private fun storage() = listOf(
        ConnectorManifest(
            id = "aws_s3", name = "S3 / R2 Object Storage", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.LIVE, description = "Public or presigned S3 / Cloudflare R2 / Backblaze S3-compatible bucket reads.",
            authType = AuthType.CUSTOM_HEADER, baseUrl = "https://s3.amazonaws.com",
            actions = listOf(
                ConnectorAction("fetch_object", "Fetch presigned/public object", "GET an object from your S3/R2 URL.", HttpMethod.GET, "/{{objectPath}}", params = listOf(ConnectorParam("objectPath", "Bucket/Object path", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.FILE),
            setupNotes = "Set Base URL to your bucket endpoint or use presigned URLs.",
        ),
        ConnectorManifest(
            id = "dropbox", name = "Dropbox", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.OAUTH_SETUP, description = "Search and list Dropbox folders via OAuth PKCE.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.dropboxapi.com/2",
            oauthConfig = OAuthConfig("https://www.dropbox.com/oauth2/authorize", "https://api.dropboxapi.com/oauth2/token", listOf("files.metadata.read", "files.content.write")),
            actions = listOf(
                ConnectorAction("list_folder", "List Dropbox root", "List files in Dropbox root folder.", HttpMethod.POST, "/files/list_folder", bodyType = BodyType.JSON, bodyTemplate = """{"path":""}""", responsePath = "entries"),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.FILE), popular = true,
        ),
        ConnectorManifest(
            id = "box", name = "Box", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.OAUTH_SETUP, description = "Enterprise file folders and search via Box OAuth.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.box.com/2.0",
            healthCheckPath = "/users/me",
            oauthConfig = OAuthConfig("https://account.box.com/api/oauth2/authorize", "https://api.box.com/oauth2/token", listOf("root_readwrite")),
            actions = listOf(ConnectorAction("root", "List Box root items", "List files in folder 0.", HttpMethod.GET, "/folders/0/items", responsePath = "entries")),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.FILE),
        ),
        ConnectorManifest(
            id = "mega_planned", name = "MEGA", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.PLANNED, description = "End-to-end encrypted cloud storage.",
            authType = AuthType.NONE,
            limitationNote = "Standard MEGA personal storage performs client-side cryptography via the C++ MEGA SDK rather than plain REST; use MEGA S4 via S3-compatible connector instead.",
        ),
        ConnectorManifest(
            id = "pcloud", name = "pCloud", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.OAUTH_SETUP, description = "Manage files and public links via pCloud OAuth 2.0.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.pcloud.com",
            oauthConfig = OAuthConfig("https://my.pcloud.com/oauth2/authorize", "https://api.pcloud.com/oauth2_token", emptyList()),
            actions = listOf(ConnectorAction("listfolder", "List pCloud root", "Inspect folder contents.", HttpMethod.GET, "/listfolder", queryParams = mapOf("folderid" to "0"))),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.FILE),
        ),
        ConnectorManifest(
            id = "nextcloud", name = "Nextcloud", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.LIVE, description = "Self-hosted files & OCS status via App Password.",
            authType = AuthType.BASIC_AUTH, baseUrl = "https://cloud.example.com",
            healthCheckPath = "/ocs/v2.php/cloud/capabilities?format=json",
            actions = listOf(
                ConnectorAction("capabilities", "Server capabilities", "Check Nextcloud server capabilities & status.", HttpMethod.GET, "/ocs/v2.php/cloud/capabilities", queryParams = mapOf("format" to "json"), headers = mapOf("OCS-APIRequest" to "true")),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.FILE),
            setupNotes = "Override Base URL to your Nextcloud HTTPS domain and use Username + App Password.",
        ),
        ConnectorManifest(
            id = "webdav", name = "WebDAV Server", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.LIVE, description = "Connect to any HTTPS WebDAV endpoint.",
            authType = AuthType.BASIC_AUTH, baseUrl = "https://webdav.example.com",
            actions = listOf(
                ConnectorAction("get_file", "Download WebDAV text file", "GET a file path from WebDAV.", HttpMethod.GET, "/{{path}}", params = listOf(ConnectorParam("path", "File path", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.FILE),
        ),
        ConnectorManifest(
            id = "gcs", name = "Google Cloud Storage", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.OAUTH_SETUP, description = "Inspect GCS buckets and objects via OAuth token.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://storage.googleapis.com/storage/v1",
            oauthConfig = OAuthConfig("https://accounts.google.com/o/oauth2/v2/auth", "https://oauth2.googleapis.com/token", listOf("https://www.googleapis.com/auth/devstorage.read_only")),
            actions = listOf(ConnectorAction("list_objects", "List bucket objects", "List objects in a GCS bucket.", HttpMethod.GET, "/b/{{bucket}}/o", responsePath = "items", params = listOf(ConnectorParam("bucket", "Bucket name", true)))),
        ),
        ConnectorManifest(
            id = "icloud_planned", name = "Apple iCloud Drive", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.PLANNED, description = "Apple consumer iCloud storage.",
            authType = AuthType.NONE,
            limitationNote = "Apple restricts general iCloud Drive user files to Apple OS containers; no public REST API exists for Android clients.",
        ),
        ConnectorManifest(
            id = "backblaze_b2", name = "Backblaze B2", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.LIVE, description = "Authorize B2 account and inspect cloud buckets.",
            authType = AuthType.BASIC_AUTH, baseUrl = "https://api.backblazeb2.com/b2api/v2",
            healthCheckPath = "/b2_authorize_account",
            actions = listOf(ConnectorAction("authorize", "Authorize B2 account", "Verify Key ID + Application Key.", HttpMethod.GET, "/b2_authorize_account")),
        ),
        ConnectorManifest(
            id = "ftp_planned", name = "FTP / SFTP Bridge", category = ConnectorCategory.STORAGE_FILES,
            tier = ConnectorTier.PLANNED, description = "Direct raw TCP FTP/SFTP sockets.",
            authType = AuthType.NONE,
            limitationNote = "Raw FTP/SFTP sockets are planned; use WebDAV or an HTTPS bridge API for immediate access.",
        ),
    )

    private fun designMedia() = listOf(
        ConnectorManifest(
            id = "canva", name = "Canva Connect", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.OAUTH_SETUP, description = "Query Canva designs and asset folders via Connect API.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.canva.com/rest/v1",
            healthCheckPath = "/users/me",
            oauthConfig = OAuthConfig("https://www.canva.com/api/oauth/authorize", "https://api.canva.com/rest/v1/oauth/token", listOf("design:meta:read")),
            actions = listOf(ConnectorAction("designs", "List Canva designs", "Fetch your Canva designs.", HttpMethod.GET, "/designs", responsePath = "items")),
            setupNotes = "Requires a Canva Developers OAuth app Client ID.",
        ),
        ConnectorManifest(
            id = "figma", name = "Figma", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.LIVE, description = "Inspect Figma files, components, and comments.",
            authType = AuthType.API_KEY, authHeaderName = "X-Figma-Token", authPrefix = "",
            baseUrl = "https://api.figma.com/v1", healthCheckPath = "/me",
            actions = listOf(
                ConnectorAction("me", "Figma profile", "Check connected Figma user.", HttpMethod.GET, "/me"),
                ConnectorAction("file_info", "Inspect Figma file", "Read metadata for a Figma file key.", HttpMethod.GET, "/files/{{fileKey}}", queryParams = mapOf("depth" to "1"), params = listOf(ConnectorParam("fileKey", "File Key", true))),
            ),
            popular = true,
        ),
        ConnectorManifest(
            id = "adobe_cc", name = "Adobe Creative Cloud", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.OAUTH_SETUP, description = "Creative Cloud Libraries & user assets via Adobe Developer Console.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://cc-libraries.adobe.io/api/v1",
            oauthConfig = OAuthConfig("https://ims-na1.adobelogin.com/ims/authorize/v2", "https://ims-na1.adobelogin.com/ims/token/v3", listOf("openid", "creative_sdk")),
            setupNotes = "Requires an Adobe Developer Console Project Client ID.",
        ),
        ConnectorManifest(
            id = "spotify", name = "Spotify", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.OAUTH_SETUP, description = "Search tracks, view playlists, and check playback via OAuth PKCE.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.spotify.com/v1",
            healthCheckPath = "/me",
            oauthConfig = OAuthConfig("https://accounts.spotify.com/authorize", "https://accounts.spotify.com/api/token", listOf("user-read-playback-state", "playlist-read-private")),
            actions = listOf(
                ConnectorAction("playlists", "My playlists", "List your Spotify playlists.", HttpMethod.GET, "/me/playlists", responsePath = "items"),
                ConnectorAction("search", "Search tracks", "Search Spotify catalog.", HttpMethod.GET, "/search", queryParams = mapOf("type" to "track", "limit" to "8", "q" to "{{query}}"), responsePath = "tracks.items", params = listOf(ConnectorParam("query", "Song or artist", true))),
            ),
            popular = true,
        ),
        ConnectorManifest(
            id = "yt_music_planned", name = "YouTube Music", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.PLANNED, description = "YouTube Music streaming & mixes.",
            authType = AuthType.NONE,
            limitationNote = "Google provides no official YouTube Music API. Use the YouTube Data v3 connector for playlists and video search.",
        ),
        ConnectorManifest(
            id = "soundcloud", name = "SoundCloud", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.OAUTH_SETUP, description = "Tracks and playlists via SoundCloud OAuth 2.1.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.soundcloud.com",
            oauthConfig = OAuthConfig("https://secure.soundcloud.com/authorize", "https://secure.soundcloud.com/oauth/token", emptyList()),
        ),
        ConnectorManifest(
            id = "unsplash", name = "Unsplash", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.LIVE, description = "Search high-resolution stock photography.",
            authType = AuthType.API_KEY, authHeaderName = "Authorization", authPrefix = "Client-ID ",
            baseUrl = "https://api.unsplash.com",
            actions = listOf(
                ConnectorAction("search", "Search photos", "Search Unsplash photos by keyword.", HttpMethod.GET, "/search/photos", queryParams = mapOf("query" to "{{query}}", "per_page" to "8"), responsePath = "results", params = listOf(ConnectorParam("query", "Keyword", true))),
            ),
        ),
        ConnectorManifest(
            id = "pexels", name = "Pexels", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.LIVE, description = "Search royalty-free stock photos and videos.",
            authType = AuthType.API_KEY, authHeaderName = "Authorization", authPrefix = "",
            baseUrl = "https://api.pexels.com/v1",
            actions = listOf(
                ConnectorAction("search", "Search Pexels", "Search stock photos on Pexels.", HttpMethod.GET, "/search", queryParams = mapOf("query" to "{{query}}", "per_page" to "8"), responsePath = "photos", params = listOf(ConnectorParam("query", "Keyword", true))),
            ),
        ),
        ConnectorManifest(
            id = "cloudinary", name = "Cloudinary", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.LIVE, description = "Inspect cloud media usage and resources.",
            authType = AuthType.BASIC_AUTH, baseUrl = "https://api.cloudinary.com/v1_1",
            actions = listOf(ConnectorAction("usage", "Account usage", "Check Cloudinary cloud usage.", HttpMethod.GET, "/{{cloudName}}/usage", params = listOf(ConnectorParam("cloudName", "Cloud Name", true)))),
        ),
        ConnectorManifest(
            id = "imgur", name = "Imgur", category = ConnectorCategory.DESIGN_MEDIA,
            tier = ConnectorTier.LIVE, description = "Search public galleries or manage client uploads.",
            authType = AuthType.API_KEY, authHeaderName = "Authorization", authPrefix = "Client-ID ",
            baseUrl = "https://api.imgur.com/3",
            actions = listOf(ConnectorAction("gallery", "Search gallery", "Search public Imgur gallery.", HttpMethod.GET, "/gallery/search", queryParams = mapOf("q" to "{{query}}"), responsePath = "data", params = listOf(ConnectorParam("query", "Query", true)))),
        ),
    )

    private fun automationInfra() = listOf(
        ConnectorManifest(
            id = "n8n", name = "n8n Automation", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Trigger n8n webhooks and list workflows on your n8n instance.",
            authType = AuthType.API_KEY, authHeaderName = "X-N8N-API-KEY", authPrefix = "",
            baseUrl = "https://n8n.example.com", allowLocalNetwork = true,
            actions = listOf(
                ConnectorAction("workflows", "List n8n workflows", "List workflows via n8n REST API.", HttpMethod.GET, "/api/v1/workflows", responsePath = "data"),
                ConnectorAction("trigger_webhook", "Trigger n8n webhook", "POST JSON payload to an n8n webhook path.", HttpMethod.POST, "/webhook/{{webhookPath}}", bodyType = BodyType.JSON, bodyTemplate = """{"source":"jarvis","payload":"{{payload}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("webhookPath", "Webhook Path", true), ConnectorParam("payload", "Message / JSON text", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "zapier", name = "Zapier Webhooks", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Trigger Zapier Catch Hooks from Jarvis commands and workflows.",
            authType = AuthType.WEBHOOK_SECRET, baseUrl = "https://hooks.zapier.com",
            actions = listOf(
                ConnectorAction("trigger", "Trigger Zapier hook", "Send payload to a Zapier catch hook.", HttpMethod.POST, "/hooks/catch/{{hookPath}}", bodyType = BodyType.JSON, bodyTemplate = """{"event":"jarvis_trigger","message":"{{message}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("hookPath", "Hook ID path (org/hook)", true), ConnectorParam("message", "Payload message", true))),
            ),
            scopes = listOf(ConnectorScope.EXECUTE), popular = true,
        ),
        ConnectorManifest(
            id = "make_integromat", name = "Make (Integromat)", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Trigger Make custom scenario webhooks.",
            authType = AuthType.WEBHOOK_SECRET, baseUrl = "https://hook.us1.make.com",
            actions = listOf(
                ConnectorAction("trigger", "Trigger Make scenario", "POST event payload to a Make hook ID.", HttpMethod.POST, "/{{hookId}}", bodyType = BodyType.JSON, bodyTemplate = """{"source":"jarvis","data":"{{data}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("hookId", "Make Hook ID", true), ConnectorParam("data", "Data", true))),
            ),
            scopes = listOf(ConnectorScope.EXECUTE),
        ),
        ConnectorManifest(
            id = "ifttt", name = "IFTTT Webhooks", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Trigger Maker Webhooks applets on IFTTT.",
            authType = AuthType.API_KEY, baseUrl = "https://maker.ifttt.com",
            actions = listOf(
                ConnectorAction("trigger", "Trigger IFTTT event", "Fire IFTTT Maker event.", HttpMethod.POST, "/trigger/{{event}}/with/key/{{secondarySecret}}", bodyType = BodyType.JSON, bodyTemplate = """{"value1":"{{value1}}","value2":"{{value2}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("event", "Event name", true), ConnectorParam("value1", "Value 1"), ConnectorParam("value2", "Value 2"))),
            ),
            setupNotes = "Store your IFTTT Webhooks Key in Secondary Secret (or Base URL/key).",
        ),
        ConnectorManifest(
            id = "pipedream", name = "Pipedream", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Invoke Pipedream HTTP workflow endpoints.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://YOUR_ENDPOINT.m.pipedream.net",
            actions = listOf(ConnectorAction("trigger", "Invoke Pipedream endpoint", "POST JSON payload to workflow URL.", HttpMethod.POST, "/", bodyType = BodyType.JSON, bodyTemplate = """{"event":"{{event}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("event", "Event payload", true)))),
        ),
        ConnectorManifest(
            id = "home_assistant", name = "Home Assistant", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Query smart home entity states and call services.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "http://127.0.0.1:8123/api",
            healthCheckPath = "/", allowLocalNetwork = true,
            actions = listOf(
                ConnectorAction("states", "List entity states", "Fetch all Home Assistant device states.", HttpMethod.GET, "/states"),
                ConnectorAction("call_service", "Run Home Assistant service", "Toggle lights, switches, or scenes.", HttpMethod.POST, "/services/{{domain}}/{{service}}", bodyType = BodyType.JSON, bodyTemplate = """{"entity_id":"{{entityId}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("domain", "Domain (e.g. light)", true, "light"), ConnectorParam("service", "Service (e.g. toggle)", true, "toggle"), ConnectorParam("entityId", "Entity ID", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY, ConnectorScope.EXECUTE), popular = true, recommended = true,
            setupNotes = "Create a Long-Lived Access Token in Home Assistant. Use HTTPS or Tailscale for LAN endpoints.",
        ),
        ConnectorManifest(
            id = "mqtt_bridge", name = "MQTT HTTP Bridge", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Publish IoT topics via an HTTPS/local MQTT-to-HTTP bridge.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "http://127.0.0.1:8085",
            allowLocalNetwork = true,
            actions = listOf(ConnectorAction("publish", "Publish MQTT topic", "Send JSON message to topic bridge.", HttpMethod.POST, "/publish", bodyType = BodyType.JSON, bodyTemplate = """{"topic":"{{topic}}","payload":"{{payload}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("topic", "Topic", true), ConnectorParam("payload", "Payload", true)))),
        ),
        ConnectorManifest(
            id = "ntfy", name = "ntfy", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Open-source pub-sub push notifications via simple HTTP PUT/POST.",
            authType = AuthType.NONE, baseUrl = "https://ntfy.sh",
            actions = listOf(
                ConnectorAction("publish", "Publish notification", "Send alert to an ntfy topic.", HttpMethod.POST, "/{{topic}}", bodyType = BodyType.JSON, bodyTemplate = """{{message}}""", scope = ConnectorScope.MESSAGING, sensitive = true, params = listOf(ConnectorParam("topic", "Topic name", true), ConnectorParam("message", "Message", true))),
            ),
            scopes = listOf(ConnectorScope.MESSAGING), recentlyAdded = true,
        ),
        ConnectorManifest(
            id = "uptimerobot", name = "UptimeRobot", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Check website & API uptime monitors.",
            authType = AuthType.API_KEY, baseUrl = "https://api.uptimerobot.com/v2",
            actions = listOf(
                ConnectorAction("monitors", "Check monitors", "Fetch uptime monitors status.", HttpMethod.POST, "/getMonitors", bodyType = BodyType.JSON, bodyTemplate = """{"api_key":"{{token}}","format":"json"}""", responsePath = "monitors"),
            ),
        ),
        ConnectorManifest(
            id = "webhook_generic", name = "Generic Webhook", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Send signed JSON webhooks to any HTTPS automation URL.",
            authType = AuthType.WEBHOOK_SECRET, baseUrl = "https://example.com",
            actions = listOf(ConnectorAction("fire", "Send webhook", "POST JSON payload to configured endpoint.", HttpMethod.POST, "", bodyType = BodyType.JSON, bodyTemplate = """{"event":"{{event}}","value":"{{value}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("event", "Event name", true, "jarvis_event"), ConnectorParam("value", "Value")))),
        ),
        ConnectorManifest(
            id = "healthchecks_io", name = "Healthchecks.io", category = ConnectorCategory.AUTOMATION_INFRA,
            tier = ConnectorTier.LIVE, description = "Ping and inspect cron monitor checks.",
            authType = AuthType.API_KEY, authHeaderName = "X-Api-Key", authPrefix = "",
            baseUrl = "https://healthchecks.io/api/v3", healthCheckPath = "/checks/",
            actions = listOf(ConnectorAction("checks", "List checks", "List cron job status checks.", HttpMethod.GET, "/checks/", responsePath = "checks")),
        ),
    )

    private fun financeCommerce() = listOf(
        ConnectorManifest(
            id = "stripe", name = "Stripe", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.LIVE, description = "Inspect Stripe balance, customers, and recent charges (Restricted Keys recommended).",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.stripe.com/v1",
            healthCheckPath = "/balance",
            actions = listOf(
                ConnectorAction("balance", "Check Stripe balance", "Read available & pending Stripe balances.", HttpMethod.GET, "/balance"),
                ConnectorAction("charges", "Recent charges", "List last 10 charges.", HttpMethod.GET, "/charges", queryParams = mapOf("limit" to "10"), responsePath = "data"),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY), popular = true,
            setupNotes = "Always use a Stripe Restricted API Key with read-only scopes for mobile queries.",
        ),
        ConnectorManifest(
            id = "paypal", name = "PayPal", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Check transactions and orders via PayPal REST OAuth.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api-m.paypal.com",
            oauthConfig = OAuthConfig("https://www.paypal.com/signin/authorize", "https://api-m.paypal.com/v1/oauth2/token", listOf("openid")),
        ),
        ConnectorManifest(
            id = "razorpay", name = "Razorpay", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.LIVE, description = "Inspect payments and orders via Key ID & Key Secret (Basic Auth).",
            authType = AuthType.BASIC_AUTH, baseUrl = "https://api.razorpay.com/v1",
            healthCheckPath = "/payments?count=5",
            actions = listOf(
                ConnectorAction("payments", "Recent Razorpay payments", "List last 10 payments.", HttpMethod.GET, "/payments", queryParams = mapOf("count" to "10"), responsePath = "items"),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY),
        ),
        ConnectorManifest(
            id = "shopify", name = "Shopify Storefront / Admin", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.LIVE, description = "Inspect recent store orders and products with Admin token.",
            authType = AuthType.API_KEY, authHeaderName = "X-Shopify-Access-Token", authPrefix = "",
            baseUrl = "https://YOUR_STORE.myshopify.com/admin/api/2024-10",
            healthCheckPath = "/shop.json",
            actions = listOf(
                ConnectorAction("orders", "Recent orders", "Fetch recent Shopify orders.", HttpMethod.GET, "/orders.json", queryParams = mapOf("status" to "any", "limit" to "10"), responsePath = "orders"),
            ),
            setupNotes = "Set Base URL to https://your-store.myshopify.com/admin/api/2024-10.",
        ),
        ConnectorManifest(
            id = "woocommerce", name = "WooCommerce", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.LIVE, description = "Inspect WooCommerce store orders & products via REST Consumer Key.",
            authType = AuthType.BASIC_AUTH, baseUrl = "https://YOUR_STORE.com/wp-json/wc/v3",
            healthCheckPath = "/system_status",
            actions = listOf(ConnectorAction("orders", "List orders", "Fetch latest WooCommerce orders.", HttpMethod.GET, "/orders", queryParams = mapOf("per_page" to "10"))),
        ),
        ConnectorManifest(
            id = "quickbooks", name = "QuickBooks Online", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Invoices and company reports via Intuit OAuth 2.0.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://quickbooks.api.intuit.com/v3",
            oauthConfig = OAuthConfig("https://appcenter.intuit.com/connect/oauth2", "https://oauth.platform.intuit.com/oauth2/v1/tokens/bearer", listOf("com.intuit.quickbooks.accounting")),
        ),
        ConnectorManifest(
            id = "xero", name = "Xero", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Accounting invoices and contacts via Xero OAuth 2.0 PKCE.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.xero.com/api.xro/2.0",
            oauthConfig = OAuthConfig("https://login.xero.com/identity/connect/authorize", "https://identity.xero.com/connect/token", listOf("accounting.transactions.read", "offline_access")),
        ),
        ConnectorManifest(
            id = "zoho_books", name = "Zoho Books", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Invoices, expenses, and GST reports via Zoho OAuth.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://www.zohoapis.com/books/v3",
            oauthConfig = OAuthConfig("https://accounts.zoho.com/oauth/v2/auth", "https://accounts.zoho.com/oauth/v2/token", listOf("ZohoBooks.fullaccess.read")),
        ),
        ConnectorManifest(
            id = "freshbooks", name = "FreshBooks", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.OAUTH_SETUP, description = "Invoices and time tracking via FreshBooks OAuth.",
            authType = AuthType.OAUTH2_PKCE, baseUrl = "https://api.freshbooks.com",
            oauthConfig = OAuthConfig("https://auth.freshbooks.com/oauth/authorize", "https://api.freshbooks.com/auth/oauth/token", listOf("user:profile:read")),
        ),
        ConnectorManifest(
            id = "wise", name = "Wise", category = ConnectorCategory.FINANCE_COMMERCE,
            tier = ConnectorTier.LIVE, description = "Check live FX rates and Wise read-only profile balances.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.wise.com",
            healthCheckPath = "/v1/profiles",
            actions = listOf(
                ConnectorAction("rates", "Live FX rate", "Get mid-market exchange rate.", HttpMethod.GET, "/v1/rates", queryParams = mapOf("source" to "{{source}}", "target" to "{{target}}"), params = listOf(ConnectorParam("source", "From (e.g. USD)", true, "USD"), ConnectorParam("target", "To (e.g. INR)", true, "INR"))),
            ),
        ),
    )

    private fun researchKnowledge() = listOf(
        ConnectorManifest(
            id = "wikipedia", name = "Wikipedia", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Instant encyclopedic summaries and article search (No API Key needed).",
            authType = AuthType.NONE, baseUrl = "https://en.wikipedia.org/api/rest_v1",
            healthCheckPath = "/page/summary/Artificial_intelligence",
            actions = listOf(
                ConnectorAction("summary", "Wikipedia summary", "Fetch concise Wikipedia summary for any topic.", HttpMethod.GET, "/page/summary/{{topic}}", responsePath = "extract", params = listOf(ConnectorParam("topic", "Topic title", true))),
            ),
            scopes = listOf(ConnectorScope.READ_ONLY), popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "wikidata", name = "Wikidata", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Structured knowledge graph entity lookup.",
            authType = AuthType.NONE, baseUrl = "https://www.wikidata.org/w",
            actions = listOf(ConnectorAction("search", "Search Wikidata entities", "Find structured entity IDs & descriptions.", HttpMethod.GET, "/api.php", queryParams = mapOf("action" to "wbsearchentities", "format" to "json", "language" to "en", "search" to "{{query}}"), responsePath = "search", params = listOf(ConnectorParam("query", "Entity query", true)))),
        ),
        ConnectorManifest(
            id = "arxiv", name = "arXiv Papers", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Search scientific preprints in AI, CS, Physics, and Math.",
            authType = AuthType.NONE, baseUrl = "https://export.arxiv.org/api",
            actions = listOf(ConnectorAction("search", "Search arXiv papers", "Query latest matching preprints.", HttpMethod.GET, "/query", queryParams = mapOf("search_query" to "all:{{query}}", "max_results" to "5"), params = listOf(ConnectorParam("query", "Research topic", true)))),
            popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "google_scholar_planned", name = "Google Scholar", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.PLANNED, description = "Academic citation lookup.",
            authType = AuthType.NONE,
            limitationNote = "Google Scholar does not provide an official public REST API; use OpenAlex, Semantic Scholar, arXiv, or PubMed instead.",
        ),
        ConnectorManifest(
            id = "pubmed", name = "PubMed (NCBI)", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Search biomedical & life sciences research abstracts.",
            authType = AuthType.NONE, baseUrl = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils",
            actions = listOf(ConnectorAction("search", "Search PubMed", "Find PubMed IDs for medical queries.", HttpMethod.GET, "/esearch.fcgi", queryParams = mapOf("db" to "pubmed", "retmode" to "json", "retmax" to "8", "term" to "{{query}}"), responsePath = "esearchresult.idlist", params = listOf(ConnectorParam("query", "Medical query", true)))),
        ),
        ConnectorManifest(
            id = "semantic_scholar", name = "Semantic Scholar", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Search academic papers with citations & abstracts.",
            authType = AuthType.NONE, baseUrl = "https://api.semanticscholar.org/graph/v1",
            actions = listOf(ConnectorAction("search", "Search papers", "Find papers and abstracts.", HttpMethod.GET, "/paper/search", queryParams = mapOf("query" to "{{query}}", "limit" to "6", "fields" to "title,year,citationCount"), responsePath = "data", params = listOf(ConnectorParam("query", "Topic", true)))),
            recommended = true,
        ),
        ConnectorManifest(
            id = "openalex", name = "OpenAlex", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Open catalog of scholarly papers, authors, and citations.",
            authType = AuthType.NONE, baseUrl = "https://api.openalex.org",
            actions = listOf(ConnectorAction("works", "Search scholarly works", "Search open scholarly works.", HttpMethod.GET, "/works", queryParams = mapOf("search" to "{{query}}", "per-page" to "6"), responsePath = "results", params = listOf(ConnectorParam("query", "Query", true)))),
            recentlyAdded = true,
        ),
        ConnectorManifest(
            id = "duckduckgo_instant", name = "DuckDuckGo Instant", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Instant answers and related topic definitions.",
            authType = AuthType.NONE, baseUrl = "https://api.duckduckgo.com",
            actions = listOf(ConnectorAction("answer", "Instant answer", "Query DuckDuckGo Instant Answer API.", HttpMethod.GET, "/", queryParams = mapOf("q" to "{{query}}", "format" to "json", "no_html" to "1"), responsePath = "AbstractText", params = listOf(ConnectorParam("query", "Question or term", true)))),
        ),
        ConnectorManifest(
            id = "rss_reader", name = "RSS / Atom Feeds", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Fetch live RSS/Atom XML headlines for AI summaries and workflows.",
            authType = AuthType.NONE, baseUrl = "https://hnrss.org",
            actions = listOf(ConnectorAction("fetch_feed", "Fetch RSS feed", "Read latest RSS/Atom XML feed items.", HttpMethod.GET, "/{{feedPath}}", params = listOf(ConnectorParam("feedPath", "Feed path (e.g. frontpage)", true, "frontpage")))),
            popular = true, recommended = true,
        ),
        ConnectorManifest(
            id = "hacker_news", name = "Hacker News", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Top tech stories & Algolia search (No key needed).",
            authType = AuthType.NONE, baseUrl = "https://hn.algolia.com/api/v1",
            healthCheckPath = "/search?tags=front_page",
            actions = listOf(
                ConnectorAction("front_page", "HN Front Page", "Fetch top Hacker News front page stories.", HttpMethod.GET, "/search", queryParams = mapOf("tags" to "front_page", "hitsPerPage" to "8"), responsePath = "hits"),
                ConnectorAction("search", "Search HN", "Search Hacker News stories.", HttpMethod.GET, "/search", queryParams = mapOf("query" to "{{query}}", "hitsPerPage" to "8"), responsePath = "hits", params = listOf(ConnectorParam("query", "Topic", true))),
            ),
            popular = true,
        ),
        ConnectorManifest(
            id = "stackexchange", name = "Stack Exchange / Overflow", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Search Stack Overflow questions & answers.",
            authType = AuthType.NONE, baseUrl = "https://api.stackexchange.com/2.3",
            actions = listOf(ConnectorAction("search", "Search Stack Overflow", "Find top voted questions.", HttpMethod.GET, "/search/advanced", queryParams = mapOf("order" to "desc", "sort" to "votes", "site" to "stackoverflow", "q" to "{{query}}", "pagesize" to "8"), responsePath = "items", params = listOf(ConnectorParam("query", "Coding question", true)))),
        ),
        ConnectorManifest(
            id = "openweather", name = "OpenWeather", category = ConnectorCategory.RESEARCH_KNOWLEDGE,
            tier = ConnectorTier.LIVE, description = "Current weather & forecasts with your OpenWeather API key.",
            authType = AuthType.API_KEY, apiKeyQueryParam = "appid", baseUrl = "https://api.openweathermap.org/data/2.5",
            actions = listOf(ConnectorAction("current", "Current weather", "Check live city weather.", HttpMethod.GET, "/weather", queryParams = mapOf("q" to "{{city}}", "units" to "metric"), params = listOf(ConnectorParam("city", "City name", true)))),
        ),
    )

    private fun customDeveloper() = listOf(
        ConnectorManifest(
            id = "custom_rest_template", name = "Custom REST API", category = ConnectorCategory.CUSTOM_DEVELOPER,
            tier = ConnectorTier.LIVE, description = "Call any authenticated or public HTTPS REST endpoint.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.example.com",
            actions = listOf(ConnectorAction("get_endpoint", "GET resource", "Execute GET call against custom URL.", HttpMethod.GET, "/{{path}}", params = listOf(ConnectorParam("path", "Path", false, "")))),
            recommended = true,
        ),
        ConnectorManifest(
            id = "custom_graphql_template", name = "Custom GraphQL", category = ConnectorCategory.CUSTOM_DEVELOPER,
            tier = ConnectorTier.LIVE, description = "Send GraphQL queries & mutations to any HTTPS endpoint.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.example.com/graphql",
            actions = listOf(ConnectorAction("query", "Run GraphQL query", "Execute GraphQL operation.", HttpMethod.POST, "", bodyType = BodyType.GRAPHQL, bodyTemplate = """{"query":"{{query}}"}""", params = listOf(ConnectorParam("query", "GraphQL query", true)))),
        ),
        ConnectorManifest(
            id = "openapi_template", name = "OpenAPI 3.x Spec", category = ConnectorCategory.CUSTOM_DEVELOPER,
            tier = ConnectorTier.LIVE, description = "Import OpenAPI/Swagger JSON specs into instant Jarvis actions.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://api.example.com",
            actions = emptyList(), recentlyAdded = true,
        ),
        ConnectorManifest(
            id = "webhook_sender_sdk", name = "Outbound Webhook SDK", category = ConnectorCategory.CUSTOM_DEVELOPER,
            tier = ConnectorTier.LIVE, description = "Publish structured JSON events to servers or CI pipelines.",
            authType = AuthType.WEBHOOK_SECRET, baseUrl = "https://hooks.example.com",
            actions = listOf(ConnectorAction("send", "POST Webhook", "Emit webhook payload.", HttpMethod.POST, "", bodyType = BodyType.JSON, bodyTemplate = """{"event":"{{event}}"}""", scope = ConnectorScope.EXECUTE, sensitive = true, params = listOf(ConnectorParam("event", "Event", true)))),
        ),
        ConnectorManifest(
            id = "mcp_streamable", name = "MCP Server (Streamable HTTP)", category = ConnectorCategory.CUSTOM_DEVELOPER,
            tier = ConnectorTier.LIVE, description = "Connect Model Context Protocol servers in MCP Manager.",
            authType = AuthType.BEARER_TOKEN, baseUrl = "https://mcp.example.com/mcp",
            actions = emptyList(), recommended = true, recentlyAdded = true,
        ),
        ConnectorManifest(
            id = "local_bridge_sdk", name = "Local Device / LAN Bridge", category = ConnectorCategory.CUSTOM_DEVELOPER,
            tier = ConnectorTier.LIVE, description = "Connect loopback agent tools (Termux / localhost servers).",
            authType = AuthType.BEARER_TOKEN, baseUrl = "http://127.0.0.1:8080",
            allowLocalNetwork = true,
            actions = listOf(ConnectorAction("health", "Local health check", "Ping local loopback bridge.", HttpMethod.GET, "/health")),
        ),
    )
}
