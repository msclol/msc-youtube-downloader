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

Puis ouvre **http://localhost:8080** dans ton navigateur (l'application n'est accessible que depuis ta machine).

1. Colle un lien : l'aperçu (titre, miniature, durée) s'affiche.
2. Choisis :
   - **Meilleure qualité** : la meilleure image et le meilleur son, sans réglage ;
   - **Vidéo** : résolution (jusqu'à 4K/8K selon la source), conteneur **MP4 / WebM / MKV**,
     codec **H.264 / VP9 / AV1**, et HDR si la vidéo en propose ;
   - **Audio seul** : **MP3, M4A (AAC), Opus, FLAC ou WAV**.
3. Clique sur **Télécharger** : la progression s'affiche en direct, tu peux lancer plusieurs
   téléchargements (2 à la fois, les suivants attendent) et en annuler.

### Playlists

Colle le lien d'une playlist (ou d'une chaîne, d'un album...) : la liste des vidéos s'affiche.
Coche celles que tu veux, choisis le format, et l'application les télécharge une par une, rangées
dans un dossier au nom de la playlist, numérotées dans l'ordre (`01 - …`, `02 - …`).
Pour un lien YouTube « vidéo dans une playlist » (`watch?v=…&list=…`), un bouton permet de
choisir entre la vidéo seule et toute la playlist.

### Historique

L'onglet **Historique** garde tous les téléchargements terminés (ou en échec), même après un
redémarrage : recherche par titre, lien ou playlist, **Retélécharger** avec les mêmes réglages,
**Enregistrer** si le fichier est toujours là, et retrait d'une ligne (le fichier, lui, est conservé).
L'historique est une petite base H2 dans `~/.msc-downloader`.

Les fichiers arrivent dans `~/Downloads/MSC-Downloader` (modifiable dans
`src/main/resources/application.yml`). Le bouton **Enregistrer** permet aussi de les récupérer
depuis le navigateur. Un fichier existant n'est jamais écrasé : le suivant est nommé `... (2).mp4`.

> Bon à savoir : la résolution, le codec et le HDR sont des **préférences**. Si la combinaison exacte
> n'existe pas, yt-dlp prend la plus proche. Le WebM n'accepte pas le H.264 : si la source n'a que du
> H.264, la vidéo est réencodée en VP9 (plus long).

## API

| Méthode | Adresse | Rôle |
|---|---|---|
| GET | `/api/status` | yt-dlp et ffmpeg sont-ils trouvés ? |
| POST | `/api/info` | analyse un lien : vidéo ou playlist (`{"url": "...", "videoOnly": false}`) |
| POST | `/api/jobs` | lance un téléchargement (`{"url": "...", "options": {"mode": "AUDIO", "audioFormat": "OPUS"}}`) |
| POST | `/api/jobs/playlist` | télécharge une sélection de vidéos d'une playlist |
| GET | `/api/jobs` | liste des téléchargements |
| GET | `/api/jobs/stream` | avancement en direct (Server-Sent Events) |
| GET | `/api/jobs/{id}/file` | récupère le fichier terminé |
| DELETE | `/api/jobs/{id}` | annule un téléchargement |
| DELETE | `/api/jobs` | retire les téléchargements terminés de la liste |
| GET | `/api/history?q=&page=` | historique, avec recherche |
| GET | `/api/history/{id}/file` | récupère un fichier de l'historique |
| DELETE | `/api/history/{id}` | retire une ligne de l'historique |
| DELETE | `/api/history` | vide l'historique |

## Tests

```bash
./mvnw test
```

Les tests utilisent un faux yt-dlp (`src/test/resources/fake-tools/yt-dlp`) : pas besoin de réseau.

## Feuille de route

1. ✅ Fondations : projet Spring Boot, service Java qui pilote yt-dlp
2. ✅ Page web : coller un lien, aperçu, choix du format (MP4/WebM/MKV, H.264/VP9/AV1, jusqu'à 4K/8K/HDR ;
   audio MP3/M4A/Opus/FLAC/WAV), barre de progression en direct
3. ✅ Playlists entières et historique des téléchargements
4. Finitions : design, gestion des erreurs, lancement en un clic
