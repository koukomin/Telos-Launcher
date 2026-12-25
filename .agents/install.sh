#!/usr/bin/env bash
set -euo pipefail

# Idempotent cloud environment setup for Telos Launcher.
# Ensures Android SDK 37.2, Build-Tools 37.0.0, NDK 27.0.12077973, CMake 3.22.1,
# OpenJDK 17 (for :libs:kotpass alongside JDK 21), and a Gradle Maven Central
# mirror init script are configured non-interactively.

ANDROID_SDK_DIR="${ANDROID_HOME:-/opt/android-sdk}"

# 1. Persist Android SDK environment variables in ~/.bashrc for non-interactive shells.
touch "${HOME}/.bashrc"
sed -i '/case \$- in/,/esac/d' "${HOME}/.bashrc" 2>/dev/null || true
grep -qxF "export ANDROID_HOME=${ANDROID_SDK_DIR}" "${HOME}/.bashrc" || echo "export ANDROID_HOME=${ANDROID_SDK_DIR}" >> "${HOME}/.bashrc"
grep -qxF "export ANDROID_SDK_ROOT=${ANDROID_SDK_DIR}" "${HOME}/.bashrc" || echo "export ANDROID_SDK_ROOT=${ANDROID_SDK_DIR}" >> "${HOME}/.bashrc"
export ANDROID_HOME="${ANDROID_SDK_DIR}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_DIR}"

# 2. Ensure OpenJDK 17 toolchain is available for :libs:kotpass (keeps JDK 21 default).
if [ ! -d "/usr/lib/jvm/java-17-openjdk-amd64" ] && [ ! -d "/usr/lib/jvm/java-17-openjdk-arm64" ]; then
    if command -v apt-get >/dev/null 2>&1; then
        sudo DEBIAN_FRONTEND=noninteractive apt-get update -qq
        sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq openjdk-17-jdk-headless
    fi
fi

# 3. Ensure required Android SDK platform, build-tools, NDK, and CMake are installed.
if command -v sdkmanager >/dev/null 2>&1 && [ -d "${ANDROID_SDK_DIR}" ]; then
    MISSING_PKGS=()
    [ -d "${ANDROID_SDK_DIR}/platforms/android-37.2" ] || MISSING_PKGS+=("platforms;android-37.2")
    [ -d "${ANDROID_SDK_DIR}/build-tools/37.0.0" ] || MISSING_PKGS+=("build-tools;37.0.0")
    [ -d "${ANDROID_SDK_DIR}/ndk/27.0.12077973" ] || MISSING_PKGS+=("ndk;27.0.12077973")
    [ -d "${ANDROID_SDK_DIR}/cmake/3.22.1" ] || MISSING_PKGS+=("cmake;3.22.1")

    if [ "${#MISSING_PKGS[@]}" -gt 0 ]; then
        yes | sdkmanager --licenses >/dev/null 2>&1 || true
        sdkmanager "${MISSING_PKGS[@]}"
    fi
fi

# 4. Route Maven Central through Google's official mirror and prioritize Google Maven
#    ahead of gradlePluginPortal() so cloud egress IPs avoid HTTP 429 from repo.maven.apache.org.
mkdir -p "${HOME}/.gradle/init.d"
cat <<'EOF' > "${HOME}/.gradle/init.d/maven-central-mirror.gradle"
def mirrorUrl = "https://maven-central.storage-download.googleapis.com/maven2"

def rewriteRepos = { repos ->
    repos.all { repo ->
        if (repo instanceof MavenArtifactRepository) {
            def url = repo.url?.toString() ?: ""
            if (url.startsWith("https://repo.maven.apache.org/maven2") ||
                url.startsWith("https://repo1.maven.org/maven2")) {
                repo.setUrl(mirrorUrl)
            }
        }
    }
}

gradle.beforeSettings { settings ->
    settings.pluginManagement.repositories {
        google()
        maven {
            name = "GoogleMavenCentralMirror"
            url = mirrorUrl
        }
    }
    rewriteRepos(settings.pluginManagement.repositories)
    rewriteRepos(settings.dependencyResolutionManagement.repositories)
}

allprojects {
    rewriteRepos(buildscript.repositories)
    rewriteRepos(repositories)
}
EOF
