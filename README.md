# KiaPlay v0.1

Launcher estilo CarPlay para tablets Android viejas. Sin librerías externas, vistas nativas y
dibujo plano (sin sombras ni blur) para que se mueva fluido.

## Compatibilidad
Funciona desde Android 4.4 (API 19). En 4.4 el widget de Música es una versión simple.
La tablet no necesita internet: compila el APK en la PC y pásalo por Bluetooth
(activa Ajustes > Seguridad > Orígenes desconocidos para instalarlo).

## Cómo compilarlo
1. Instala Android Studio (gratis) en una PC.
2. File > Open > carpeta `KiaPlay`. Deja que sincronice Gradle (descarga lo necesario).
3. Activa en la tablet Opciones de desarrollador > Depuración USB, conéctala y pulsa Run.
   (O Build > Build APK, pasas el .apk a la tablet e instalas.)
4. Pulsa el botón Home: Android pregunta qué pantalla de inicio usar, elige KiaPlay > Siempre.

## Qué hace hoy
- Widgets: Reloj, Música (carátula, título y botones de cualquier app que suene en la tablet),
  Velocidad por GPS, Todas las apps.
- Modo Editar: arrastra un widget para moverlo, ◢ para cambiar tamaño, ✕ para borrarlo,
  "+ Widget" para añadir, "Fondo" para elegir tu imagen. Todo se guarda solo.
- Bluetooth: abre los ajustes del sistema para emparejar con el carro.
- Música: activa una vez KiaPlay en Ajustes > Acceso a notificaciones (toca el widget de música).

## Dónde cambiar cosas
- `Layout.kt`: diseño por defecto.
- `Widgets.kt`: cada widget (para crear uno nuevo, heredas de KiaWidget y lo registras en WidgetFactory).
- `Dashboard.kt`: tarjetas, arrastre y tamaño.
- `MainActivity.kt`: barra inferior, fondo, pantalla completa.

## Pendiente (siguiente fase)
- Enlace con el iPhone (ver notas en la conversación).
- Navegación/mapa, atajos favoritos, temas de color.

Nota: este código no se compiló en el entorno donde se escribió. Si Android Studio marca algún
error, pásalo tal cual para corregirlo.

## v0.3 - Música del iPhone vía DiPlay en segundo plano (Android 4.4)
- Botón **CarPlay** (en el widget de apps): abre DiPlay para conectar el iPhone. Luego pulsa Home:
  KiaPlay vuelve al frente y DiPlay sigue conectado en segundo plano (según el código de DiPlay,
  su sesión sobrevive a su pantalla).
- El widget de **Música** lee título, artista y carátula de lo que suene (RemoteController, API 19)
  y los botones mandan play/pausa/siguiente/anterior a esa app.
- Activa una vez KiaPlay en Ajustes > Seguridad > Acceso a notificaciones (la app te lo pide).
- En DiPlay baja resolución y cuadros por segundo para que la tablet vaya fluida.
