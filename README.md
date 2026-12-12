# Nolan Games

Jogos retrô e educativos feitos para o meu filho, Nolan, rodando em um velho Samsung GT-I5500B (Android 2.2 Froyo, API 8, tela 240x320).

Cada jogo é um app Android independente, escrito em Java puro (sem bibliotecas externas), compilado com JDK 8 e o SDK legado do Froyo.

## Jogos

- **Clássicos:** snake, tetris, breakout, invaders, pacman, flappy, riverraid, bomber, mario, sokoban, hanoi, restaum, slide, flow, canos, forca, simon, angry, ninja, plantas, battle, gravity
- **Alfabetização (português):** letras, silaba, balao, caca, snakeletras, bichinho
- **Criativos:** draw, craft (3D com OpenGL ES), piano, drums, studio
- **Aventura:** selva
- **Utilitário:** tubo (player de YouTube seguro para crianças)

Cada pasta tem seu próprio `README.md` com controles e detalhes.

## Estrutura de um jogo

```
<jogo>/
├── AndroidManifest.xml
├── build.sh
├── README.md
├── res/drawable-{ldpi,mdpi,hdpi}/icon.png
└── src/com/nolan/<jogo>/
```

Os ícones-fonte ficam em `icons/svg/`.

## Como compilar e instalar

O SDK legado fica em `android-froyo-sdk/` (JDK 8, android-8, build-tools 21.1.2, platform-tools). Com o celular conectado via USB:

```
./<jogo>/build.sh install
adb shell am start -n com.nolan.<jogo>/.MainActivity
```

O `build.sh` compila com `-source 1.6 -target 1.6` e assina com SHA1, pois o Froyo não verifica SHA-256.

## Notas

- Mundo fixo de 240x360 escalado para a tela; texto da interface em português do Brasil.
- Veja `CLAUDE.md` e `NOTES.md` para detalhes do dispositivo e lições aprendidas.
- Ideias de novos jogos em `GAME_IDEAS.md`.
