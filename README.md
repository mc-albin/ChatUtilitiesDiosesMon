# ChatUtilities DiosesMon

Panel de utilidades para el servidor DiosesMon (Minecraft 1.21.1, Fabric). Reúne en una sola ventana el chat (general, clan, alianza, privados, raids y comercio), los teletransportes, los pagos, los amigos, el baltop, el tiempo de juego y los accesos rápidos. Sin bordes, con temas de color: seis paletas y una personalizada con tus propios colores (RGB o código hexadecimal).

## Instalación

1. Copia `ChatUtilitiesDiosesMon.jar` en la carpeta `mods` de tu instancia.
2. Requisitos: Fabric Loader 0.16 o superior, Fabric API (0.102 o superior para 1.21.1), Cobblemon 1.7 o superior y Java 21.
3. El servidor no necesita instalar nada. El mod es solo de cliente.
4. No lo instales junto a Amanecer Dorado: los dos usan la misma tecla.

## Uso

- **H** abre o cierra el panel. Se cambia en Opciones > Controles > ChatUtilities DiosesMon.
- La primera vez que entras a un mundo después de instalarlo, sale un aviso arriba a la izquierda: "Pulsa H para abrir el panel". Solo sale una vez.
- La configuración se abre con el **engranaje** de la cabecera del panel. Tiene cinco pestañas: Avisos, Sonidos, Tamaños, Comandos y Tema.
- La configuración se guarda en `config/chatutilitiesdiosesmon.json`.

## Diseño del panel

- **Pestañas arriba**, tipo carpeta. Los mensajes sin leer salen dentro de la pestaña, por ejemplo "Clan (12)".
- **Cabecera**: icono y nombre de la pestaña abierta, buscador de palabras, **⇄** para cambiar el diseño, engranaje y ✕.
- **Dos diseños**, se cambian con ⇄ o en Configuración > Comandos:
  - **Lateral**: secciones y comandos rápidos en columnas al lado del panel. Cada columna puede ir a la izquierda o a la derecha. Si los comandos no caben, se achican un poco y luego se desplazan con la rueda o con las flechas ▲ ▼.
  - **Horizontal**: comandos rápidos arriba del panel y secciones en una franja al fondo del panel.
- **Secciones**: Chat, TP, Pagos, Amigos, Info, Homes y Protecciones.
- **Mover**: mantén el clic derecho en la cabecera para mover el panel. Las barras se mueven con sus puntitos ⋮ y se giran con ↻. Todo se acomoda con cuadrícula e imán.
- **Clic derecho en cualquier nombre** del chat, privados, raids, TP, pagos, amigos o baltop: TPA | TPH, MSG, PAGAR, INV. RAID y + AMIGO. Si tienes un TP pendiente con esa persona, el botón cambia a **Cancelar TP**.

## Accesos rápidos

| Icono | Acción | Comando |
|---|---|---|
| Máquina de curación | Curar Pokémon | `/pokeheal` |
| Filete | Comer | `/feed` |
| Yunque | Reparar todo | `/repair all` |
| Cama | Modo AFK | `/afk` |
| PC de Cobblemon | Abrir PC | `/pc` |
| Huevo | Guardería | `/guarderia` |
| Manzana dorada | Curarme | `/heal` |
| Brújula | Volver atrás | `/back` |
| Baya | Abrir bayas | `/bayas` |
| Huevo de tortuga | Eclosionar, elige el hueco 1 a 6 | `/hatch <n>` |
| Esmeralda | Abrir GTS | `/gts` |
| Saco | Mochila | `/pv` |

Cada uno se activa o desactiva en **Configuración > Comandos**. Los que el servidor no tiene se ocultan solos.

El botón **AFK** está **verde** si no estás AFK y **rojo** si lo estás; mientras estás AFK, el tiempo se ve en pequeño dentro del mismo botón. El estado sale de los mensajes del servidor, así que también cambia si el servidor te quita el AFK al moverte.

## Pestañas del chat

| Pestaña | Qué muestra | Cómo envía |
|---|---|---|
| General | Chat de jugadores y avisos de legendarios (aparición y captura). Nada más del servidor. | Chat normal o `/comando` |
| Clan | Mensajes del clan. | `/clan chat <mensaje>` |
| Alianza | Mensajes de los clanes aliados. | `/clan chat <mensaje>` |
| Privados | Arriba, tus **amigos en línea**; debajo, tus conversaciones (cabeza, botón TP y ✕). Mensajes en burbujas a la derecha. "Nuevo chat…" abre una conversación nueva. | `/msg <jugador> <mensaje>` |
| Raids | Arriba, las raids que lideran tus amigos con el botón **Unirme**. Debajo, las raids anunciadas con el mensaje completo, botón **TPA**, que cambia a **Cancel** mientras tu solicitud espera, y botón **MSG**. A la derecha, tu grupo de raid. | `/raids …` |
| Comercio | Mensajes de compra, venta y cambio del chat público. | Chat normal |

**Buscador de palabras**: filtra la pestaña abierta (General, Clan, Alianza, Privados y Comercio). Busca en el texto, el autor y el tag, sin distinguir mayúsculas ni tildes. Con varias palabras, muestra las líneas que tienen todas. Si no hay coincidencias dice "Sin resultados de búsqueda".

**Historial guardado**: los mensajes se guardan entre sesiones en `config/chatutilitiesdiosesmon/history/` (general, clan y privados, 2000 líneas cada uno), así que el buscador también encuentra mensajes de días anteriores.

## TP y Pagos

- **TP** tiene dos pestañas:
  - **Teletransporte**: envío de `/tpa`, `/tpahere` y `/tpcancel`, y las solicitudes recibidas con Aceptar y Rechazar.
  - **Historial**: tabla con fecha, jugador, tipo y estado. Tus solicitudes que siguen esperando tienen botón **Cancel**.
- **Pagos** tiene dos pestañas:
  - **Pagos**: jugador, moneda, cantidad con botones +1K, +10K, +100K y +1M, y confirmación en dos clics.
  - **Historial**: tabla con fecha, jugador, cantidad y estado de cada pago:
    - **Pagado**: el servidor respondió "Has enviado…".
    - **Rechazado**: el servidor respondió con un error justo después del pago, o un pago en Pokédólares no se confirmó en 12 segundos.
    - **Enviando…**: esperando la respuesta del servidor.
    - **Sin confirmar**: Battle Points y Safari Points, de los que no se conoce el mensaje de confirmación.
    - **Recibido**: pagos que te enviaron.

## Amigos · beta

- Solo entre jugadores que usan el mod. Nada pasa por el chat del servidor.
- La cuenta se crea sola al entrar a DiosesMon. Cada cuenta tiene un **código de amigo** de 9 cifras; se agrega a alguien con su código o con su nombre.
- Las cuentas premium se verifican con la firma de Mojang y nadie más puede usar ese nombre. Si una cuenta no premium entra desde otro PC, sale el aviso **Fui yo / No fui yo**.
- Lista de amigos con conectado, raid actual, **Unirme**, TPA y MSG. Solicitudes con aceptar, rechazar y bloquear.
- Pestaña **Equipos**: tus PCs, "solo equipos conocidos" y jugadores bloqueados.
- Cuando lideras una raid, tus amigos la ven y pueden pedir unirse; te llega como **♥ nombre** en tu pestaña Raids, con Invitar.
- El botón **Mi raid: visible / oculta**, junto a tu código, decide si tus amigos ven tu raid.
- El mod se conecta a Amigos solo después de que DiosesMon confirma tu inicio de sesión, nunca desde la sala de login.

## Info

- **Baltop**: ranking de Pokédólares, Battle Points y Safari Points con páginas. Clic en un jugador muestra su tiempo de juego.
- **Tiempo de juego**: escribe un nick y pulsa Ver, o pulsa **Mi tiempo**.

## Homes

- Tus homes y los del clan, juntando todas las páginas del menú del clan.
- Categorías propias: crea, renombra, borra y arrastra homes con clic derecho.
- Buscador y un icono a elección (cualquier ítem del juego) para cada home.

## Protecciones

- **Mis protecciones**: las tuyas y en las que eres miembro, con información, TP en un clic y alias.
- **Aquí**: la protección donde estás, con tamaño, fecha, dueños, veteranos y miembros.
- La lista se guarda; se vuelve a pedir solo si cambió o con ↻.
- Categorías, buscador e iconos como en Homes.

## Responder mensajes privados

- Pasa el mouse por un mensaje privado y pulsa **↩**, o haz doble clic sobre él.
- Sale "Respondiendo a…" sobre la caja de texto. El mensaje se envía normal por el chat.
- Los jugadores con el mod ven la cita encima, como en WhatsApp. El texto citado nunca sale de tu PC: solo viaja una huella para que el otro mod la encuentre en su propio chat.

## Guardería

- Avisos de crianza iniciada, huevo listo y eclosión, con sonidos propios.
- Temporizador de cada hueco en pantalla.

## Perfil

- Tu libro: frase, clan (lo lee del servidor), tiempo de juego, Pokémon favorito en 3D, tus 6 mejores Pokémon y hasta 3 especialidades.
- Se abre con el cuadro de tu cabeza pegado al panel. Arrástralo por el borde izquierdo, derecho o de abajo para moverlo.
- Cada Pokémon muestra su tamaño (Tiny a Huge) y una ✕ para quitarlo.

## Fichas de Pokémon e ítems

- En Privados y en Clan, la Poké Ball y el cofre junto a Enviar comparten la ficha de un Pokémon o de un ítem.
- Solo viaja entre jugadores con el mod, por el servidor de Amigos. Nada sale al chat del juego.

## Comercio

- **Tablero**: anuncios de Pokémon, ítems y servicios, con buscador, orden y filtros.
- **Publicar**: precio en Pokédólares, Battle P. o Safari P., o a cambio de otra cosa. Cada anuncio dura 3 días.
- **Mis anuncios**: renovar o quitar.
- **Recados**: mensajes que se guardan 7 días aunque el otro no esté conectado. Una conversación por jugador y, dentro, una por anuncio. Al responder puedes ofrecer un precio.

## Ícono del mod

- Los jugadores con el mod llevan su ícono al final del nombre en Tab, sobre la cabeza y en el chat del clan. Se apaga en Configuración.

## Avisos, animación y tamaños

- Los avisos de privados, TP y raids, y cada mensaje del clan, usan la misma animación: aparece la cabeza del jugador, se abre el mensaje, se esconde de derecha a izquierda, queda la cabeza y se desvanece. Los mensajes del clan salen uno por uno, apilados.
- El aviso de TP dice "Nombre quiere ir hacia ti · Pulsa G para responder". Si pulsas la tecla del panel mientras se ve, el panel se abre directo en TP. Con un aviso de privado, se abre directo en esa conversación.
- En las listas de mensajes, si subes, aparece el botón **↓ Bajar** para volver al último mensaje.
- En la caja de mensaje del panel, **↑** y **↓** recorren los mensajes que enviaste, como en el chat de Minecraft.
- **Mensajes del clan en pantalla**: 2 a la vez por defecto (de 1 a 5 en Configuración). Si llega otro, el más viejo se cierra cuando lleva al menos 2 segundos visible y el nuevo ocupa su lugar. En "Mover avisos" se ven los huecos numerados donde saldrá cada mensaje.
- **Chat de Minecraft**: el mod lo oculta del HUD (los mensajes siguen llegando y T lo abre normal). El botón del cartel en la barra de comandos lo muestra u oculta: verde visible, rojo oculto.
- **Clan solo cabezas**: en lugar de los mensajes del clan y la alianza, sale la cabeza de cada jugador que escribió con cuántos mensajes no has leído. Desaparece al leerlos o un rato después.
- **Aviso de amistad**: solicitudes de amistad y avisos de otro PC, movible como los demás.
- Privados, TP y clan tienen cada uno su propia escala.
- **Configuración > Avisos**: qué avisos salen, duración, visor del clan y opacidad. "Mover avisos" para colocarlos y, arrastrando la esquina dorada, agrandarlos o achicarlos enteros (caja, cabeza y texto) entre 50% y 200%. Los avisos muestran siempre el mensaje completo: la caja crece hacia abajo lo necesario.
- **Configuración > Sonidos**: un tono y un volumen para TP, privados y clan.
- **Configuración > Tamaños**: tamaño del panel (Pequeño, Normal, Grande), ancho de los avisos de privados y TP, ancho y líneas del visor del clan.
- **Configuración > Comandos**: diseño del panel, lado de cada columna y qué comandos rápidos se muestran.

## Temas de color

**Configuración > Tema**. Pulsa una paleta y todo el mod cambia al momento: panel, configuración, avisos flotantes y visor del clan.

| Tema | Acento | Fondo |
|---|---|---|
| Océano (por defecto) | `#5CC8FF` | `#06121F` |
| Esmeralda | `#5CE6A0` | `#061A10` |
| Amatista | `#C79BFF` | `#140A22` |
| Carmesí | `#FF6B7F` | `#1E070B` |
| Sakura | `#FF9ED2` | `#1F0A16` |
| Noche | `#D8DEE9` | `#111418` |
| Personalizado | tú eliges | tú eliges |

**Personalizado**: para el color de acento y para el fondo hay un campo de **código hexadecimal** (`#5CC8FF`, `5CC8FF` o la forma corta `#5CF`) y tres barras (Rojo, Verde y Azul, de 0 a 255), con una vista previa. Un código completo se aplica mientras lo escribes y las barras se mueven solas; uno incompleto sale en rojo. La primera vez parte de los colores del tema que tenías. El resto de la paleta (textos, bordes, tarjetas, campos) se calcula sola a partir de esos dos colores. Si eliges un fondo claro, los textos pasan a oscuro. Los colores fijos con significado (verde de éxito, rojo de error, azul de privados y alianza, colores de las monedas) no cambian.

Se guarda en `config/chatutilitiesdiosesmon.json` (`theme`, `customAccent`, `customBase`).

## Actualizador

Revisa las versiones en https://github.com/mc-albin/ChatUtilitiesDiosesMon. Si hay una nueva, sale el botón "Actualizar", comprueba la huella SHA-256 y se instala al cerrar el juego.

Para publicar una versión nueva: `.\publicar.ps1 1.x.x "notas"`.

## Compilar

Requiere el JDK 21.

```
./gradlew build
```

El jar queda en `build/libs/ChatUtilitiesDiosesMon.jar`.

La dirección del servidor de amigos se lee de `friends.local`, que no está en el repositorio, y se guarda cifrada dentro del jar. Sin ese archivo el mod compila igual y Amigos pide la dirección.

## Estructura

```
chatutilities/
  core/            lógica (chat, TP, pagos, raids, amigos, baltop y tiempo de juego, sonidos, config)
  fabric/          entrypoint y eventos de Fabric
  ui/              panel, configuración, editor de posiciones, Theme (paleta)
    section/       una clase por apartado
    widget/        botones, campos, listas de mensajes, burbujas y selector de jugador
  hud/             avisos flotantes y animación de llegada
```
