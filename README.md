# MSC YouTube Downloader

Application web **personnelle** qui tourne sur ton ordinateur pour télécharger des vidéos
(YouTube et [plus de 1 000 autres sites](https://github.com/yt-dlp/yt-dlp/blob/master/supportedsites.md))
en vidéo ou en audio.

- **Java 25** + **Spring Boot 4** (Maven)
- **[yt-dlp](https://github.com/yt-dlp/yt-dlp)** fait l'extraction et le téléchargement, piloté depuis Java
- **ffmpeg** assemble et convertit (MP4, MP3...)

> Usage personnel uniquement : ne télécharge que des contenus que tu as le droit de conserver.

## Installation (Mac Apple Silicon)

Avec [Homebrew](https://brew.sh) :

```bash
brew install openjdk@25 yt-dlp ffmpeg
```

Puis, si `java -version` n'affiche pas 25, ajoute ceci à ton `~/.zshrc` :

```bash
export JAVA_HOME="/opt/homebrew/opt/openjdk@25"
export PATH="$JAVA_HOME/bin:$PATH"
```

Pense à mettre yt-dlp à jour de temps en temps (les sites changent souvent) : `brew upgrade yt-dlp`.

## Lancer l'application

```bash
./mvnw spring-boot:run
```

L'application écoute sur http://localhost:8080 (uniquement depuis ta machine).
Les fichiers arrivent dans `~/Downloads/MSC-Downloader` (modifiable dans
`src/main/resources/application.yml`).

## API (étape 1)

```bash
# yt-dlp et ffmpeg sont-ils trouvés ?
curl localhost:8080/api/status

# Infos sur une vidéo, sans télécharger
curl -X POST localhost:8080/api/info -H 'Content-Type: application/json' \
  -d '{"url":"https://www.youtube.com/watch?v=..."}'

# Télécharger en vidéo (VIDEO_MP4) ou en audio (AUDIO_MP3)
curl -X POST localhost:8080/api/download -H 'Content-Type: application/json' \
  -d '{"url":"https://www.youtube.com/watch?v=...","type":"VIDEO_MP4"}'
```

## Tests

```bash
./mvnw test
```

Les tests utilisent un faux yt-dlp (`src/test/resources/fake-tools/yt-dlp`) : pas besoin de réseau.

## Feuille de route

1. ✅ Fondations : projet Spring Boot, service Java qui pilote yt-dlp
2. Page web : coller un lien, aperçu, choix du format (MP4/WebM/MKV, H.264/VP9/AV1, jusqu'à 4K/8K/HDR ;
   audio MP3/M4A/Opus/FLAC/WAV), barre de progression en direct
3. Playlists entières et historique des téléchargements
4. Finitions : design, gestion des erreurs, lancement en un clic
