# Alarma Suave: diseño (versión 1)

## Intención
Victor quiere despertar de a poco: entre 10 y 20 minutos antes de la alarma oficial suenan sonidos relajantes que suben de volumen suavemente, y luego suena la alarma. Debe funcionar con el celular bloqueado o suspendido.

## Metas
- Suena de forma confiable con el celular bloqueado, suspendido o reiniciado.
- Uso muy simple: elegir hora, minutos previos (10 o 20) y sonido.

## No metas (versión 1)
- Sin cuentas, sin internet, sin publicidad.
- Sin versión iPhone.
- Sin varias alarmas ni repeticiones por día (solo una alarma a la vez).

## Anti meta
Que falle una mañana y no despierte. Si hay duda entre bonito y confiable, gana confiable.

## Enfoque elegido
Android nativo en Kotlin (Victor tiene Android y pidió algo que funcione con el celular suspendido). Descartados: Expo y web envuelta, por ser menos confiables para alarmas exactas.

## Diseño
- Pantalla única: hora de la alarma, selector 10 o 20 min, selector de sonido (lluvia, olas, pájaros), botón activar.
- Dos alarmas exactas programadas con AlarmManager (setAlarmClock): una al inicio del suave, otra a la hora oficial.
- Al inicio del suave: servicio en primer plano reproduce el sonido en bucle con volumen subiendo de 5% a 60% hasta la hora oficial.
- A la hora oficial: suena la alarma fuerte con botón de apagar (pantalla sobre el bloqueo).
- Se reprograma tras reiniciar el celular.
- Permisos: alarmas exactas, notificaciones, pantalla completa.
- Sonidos: audios libres de derechos incluidos en la app (sin internet).

## Mis decisiones (Victor puede cambiarlas)
- Volumen final del suave 60%, alarma oficial al 100%.
- Entrega como archivo APK instalable.

## Pendiente del constructor
Detalles de diseño visual y nombre final de la app.
