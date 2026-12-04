# Gözlük Claude

Ray-Ban Meta gözlükte Meta AI yerine Claude'u kullanan kişisel Android uygulaması. Sesli soru
sorarsın; gerekirse uygulama gözlük kamerasıyla bir görüntü alır, sorunla birlikte Claude'a
gönderir ve yanıtı Türkçe olarak gözlüğün hoparlörlerinden okur.

## Kurulum

1. Telefondan [yazisma01/lunettes-claude-tr](https://github.com/yazisma01/lunettes-claude-tr)
   deposunun **Releases** bölümüne git ve `latest` sürümündeki `lunettes-claude.apk` dosyasını
   indirip yükle (bilinmeyen kaynaklardan yüklemeye izin vermen istenebilir).
2. **Meta AI'de geliştirici modunu aç:** gözlük takılı ve bağlıyken Meta AI → Ayarlar →
   Uygulama bilgisi → sürüm numarasına 5 kez dokun → Geliştirici modu → Etkinleştir. İstenirse
   Device Access Toolkit'i yükle.
3. Gözlük Claude'u aç → İzinleri ver → Gözlüğü Meta AI üzerinden bağla.
4. [console.anthropic.com](https://console.anthropic.com) adresinden bir **Anthropic API
   anahtarı** oluştur, uygulamadaki "2. Claude" bölümüne yapıştır → Anahtarı kaydet.
5. **Harcama limiti koy:** console.anthropic.com → Settings → Limits bölümünden aylık harcama
   limiti belirle. Gerçek güvence budur; uygulamadaki aylık bütçe (varsayılan 5 $) yalnızca
   tahmine dayalı ek bir korumadır.
6. İlk konuşmayı uygulamadan başlat ve Meta AI kamera izninde "Her zaman izin ver"i seç.
7. Hareketle başlatmak için: Meta AI'de uzun basmayı Müzik (Spotify) olarak ata; uygulamada
   bildirim erişimini ver ve gözlük takılıyken "Bekleme modu" anahtarını aç.

Konuşmayı bitirmek için "teşekkürler dostum", "görüşürüz" ya da "tamam bitti" demen yeterli.
Konuşma dili varsayılan olarak `tr-TR`'dir.

## Lisans ve kaynak

MIT lisansı (bkz. `LICENSE`). Bu uygulama [Lunettes Claude](https://github.com/triplezaxel-ai/lunettes-claude)
projesinin Türkçe sürümüdür; o da [Tupo Vision](https://github.com/KeonyRus/tupo_vision)
projesinden türetilmiştir.

---

## Açıklama (orijinal, Fransızca)

App Android personnelle qui remplace Meta AI par Claude sur des Ray-Ban Meta : tu poses une question
à voix haute, l'app prend une image avec la caméra des lunettes, l'envoie à Claude avec ta question
et te lit la réponse en français dans les branches.

Dérivée de [Tupo Vision](https://github.com/KeonyRus/tupo_vision) (licence MIT, voir `LICENSE`) :
la connexion aux lunettes, la veille par geste et la boucle voix viennent de ce projet ; ChatGPT est
remplacé par l'API Claude.

## Fonctionnement

```
appui long sur la branche (ou « Hey Meta, mets de la musique »)
  → Spotify démarre → l'app le coupe, bip, conversation ouverte
  → reconnaissance vocale sur le téléphone (tr-TR)
  → question + une image des lunettes → API Claude (Haiku par défaut)
  → synthèse vocale du téléphone → haut-parleurs des lunettes
  → arrêt automatique après 45 s sans question
```

## Garde-fous de coût

- Plafond de dépenses mensuel à fixer dans la console Anthropic (la vraie garantie).
- Budget mensuel en dollars dans l'app (5 $ par défaut), calculé d'après les tarifs Anthropic.
- Réponses limitées à 500 jetons ; la caméra n'est utilisée que si Claude en a besoin (outil « bak »).
- Compteur mensuel des jetons affiché dans l'app.

## Installation

1. Télécharger `lunettes-claude.apk` depuis la release `latest` du dépôt yazisma01/lunettes-claude-tr, sur le téléphone.
2. Meta AI → Paramètres → Infos sur l'app → toucher 5 fois la version → mode développeur → Activer,
   puis installer Device Access Toolkit si proposé.
3. Ouvrir Lunettes Claude → Accorder les autorisations → Lier les lunettes via Meta AI.
4. Coller la clé API (console.anthropic.com) → Enregistrer.
5. Démarrer une première conversation depuis l'app et choisir « Toujours autoriser » pour la caméra.
6. Pour le geste : Meta AI → appui long = Musique (Spotify) ; dans l'app, accès aux notifications
   puis interrupteur « Veille », lunettes sur le nez.

## Compilation

Chaque push sur `main` compile l'APK avec GitHub Actions et le publie dans la release `latest`.
Le résultat de compilation (journal, erreurs) est aussi poussé sur la branche `ci`.
