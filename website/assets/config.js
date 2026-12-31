/**
 * Centralized configuration for the official JARVIS website.
 * Keep githubOwner / githubRepo aligned with app/src/main/java/com/anamol/jarvis/config/AppLinks.kt.
 */
window.JARVIS_CONFIG = {
  appName: "JARVIS — Your Intelligent AI Assistant",
  shortName: "JARVIS",
  tagline: "Think. Plan. Execute.",
  packageId: "com.jarvis.assistant",
  currentVersion: "0.6.6",
  minAndroid: "Android 8.0 (API 26)",
  targetAndroid: "Android 15 (API 35)",
  githubOwner: "anamolkumar7061",
  githubRepo: "jarvis",
  websiteUrl: "https://anamolkumar7061.github.io/jarvis",
  contactEmail: "",
  upstreamLicenseUrl: "https://github.com/judejulius/jarvis",
  isRepoConfigured: function () {
    return (
      typeof this.githubOwner === "string" &&
      this.githubOwner.trim() !== "" &&
      !this.githubOwner.startsWith("YOUR_") &&
      typeof this.githubRepo === "string" &&
      this.githubRepo.trim() !== "" &&
      !this.githubRepo.startsWith("YOUR_")
    );
  },
  repoUrl: function () {
    return this.isRepoConfigured()
      ? "https://github.com/" + this.githubOwner + "/" + this.githubRepo
      : "";
  },
  releasesUrl: function () {
    return this.isRepoConfigured() ? this.repoUrl() + "/releases" : "";
  },
  releasesApiUrl: function () {
    return this.isRepoConfigured()
      ? "https://api.github.com/repos/" + this.githubOwner + "/" + this.githubRepo + "/releases?per_page=15"
      : "";
  },
  latestReleaseApiUrl: function () {
    return this.isRepoConfigured()
      ? "https://api.github.com/repos/" + this.githubOwner + "/" + this.githubRepo + "/releases/latest"
      : "";
  },
  issuesUrl: function () {
    return this.isRepoConfigured() ? this.repoUrl() + "/issues" : "";
  }
};
