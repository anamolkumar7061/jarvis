/**
 * Centralized configuration for the official Jarvis website.
 * Keep GITHUB_OWNER and GITHUB_REPO aligned with app/src/main/java/com/anamol/jarvis/config/AppLinks.kt.
 */
window.JARVIS_CONFIG = {
  appName: "JARVIS — Your Intelligent AI Assistant",
  shortName: "JARVIS",
  tagline: "Your Voice. Your Intelligence. Your Control.",
  packageId: "com.anamol.jarvis",
  currentVersion: "0.6.1",
  minAndroid: "Android 8.0 (API 26)",
  targetAndroid: "Android 15 (API 35)",
  githubOwner: "YOUR_GITHUB_OWNER",
  githubRepo: "jarvis",
  websiteUrl: "",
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
      ? "https://api.github.com/repos/" + this.githubOwner + "/" + this.githubRepo + "/releases?per_page=10"
      : "";
  },
  issuesUrl: function () {
    return this.isRepoConfigured() ? this.repoUrl() + "/issues" : "";
  }
};
