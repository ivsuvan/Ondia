/* Ondia para Mac. Programación musical, análisis acústico y guion local.
 * No usa la red, no conserva los archivos de audio y no modifica las pistas.
 * history se escribe en el reproductor solo después de oír una intervención.
 */
(() => {
    'use strict';
    // Etiquetas ID3, familias musicales e historias de la edición 1.7 de Ondia.
    const numeric="blues|rock clásico|country|dance|disco|funk|grunge|hip hop|jazz|heavy metal|new age|clásicos de otras épocas||pop|R&B|rap|reggae|rock|techno|industrial|alternativa|ska|death metal||bandas sonoras|eurotechno|ambient|trip hop|vocal|jazz funk|fusión|trance|clásica|instrumental|acid|house|música de videojuegos||góspel|noise|rock alternativo|bass|soul|punk|space|música de meditación|pop instrumental|rock instrumental|música étnica|gótico|darkwave|techno industrial|electrónica|pop folk|eurodance|dream|rock sureño|||gangsta rap|éxitos|rap cristiano|pop funk|jungle|música nativa americana|cabaret|new wave|psicodelia|rave|musicales||lo-fi|tribal|acid punk|acid jazz|polca|retro|musicales|rock and roll|hard rock|folk|folk rock|folclore|swing|fast fusion|bebop|música latina|revival|música celta|bluegrass|vanguardia|rock gótico|rock progresivo|rock psicodélico|rock sinfónico|rock lento|big band|coral|música ligera|acústica|||chanson|ópera|música de cámara|sonatas|sinfonías|||||slow jam|club|tango|samba|folclore|baladas|power ballads|soul|freestyle|dúos|punk rock|solos de batería|a capela|eurohouse|dancehall|goa|drum and bass|club house|hardcore|terror|indie|britpop||punk polaco|beat|rap cristiano|heavy metal|black metal|crossover|música cristiana|rock cristiano|merengue|salsa|thrash metal|anime|J-pop|synthpop".split('|');
    const empty=new Set(["", "unknown", "unknownartist", "unknownalbum", "unknowngenre", "desconocido", "albumdesconocido", "artistadesconocido", "generodesconocido", "sinalbum", "singenero", "sinartista", "sinestilo", "sinclasificar", "sinidentificar", "sinetiqueta", "sinetiquetas", "unknownstyle", "desconocida", "notset", "unclassified", "other", "otro", "otros", "general", "misc", "miscellaneous", "null", "none", "na", "varios", "various", "variousartists", "variosartistas", "artistasvarios", "variosinterpretes", "va", "music", "musica", "audio"]);
    const branches=[
      ["heavy metal", ["heavy metal", "metal progresivo", "metal sinfónico", "metal alternativo", "thrash metal", "nu metal", "metal gótico", "death metal melódico", "metalcore", "deathcore", "power metal", "speed metal", "doom metal", "glam metal", "folk metal", "industrial metal", "groove metal", "black metal", "death metal"]],
      ["rock", ["rock clásico", "hard rock", "rock alternativo", "rock progresivo", "rock en español", "rock latino", "rock psicodélico", "rock and roll", "rock sinfónico", "rock gótico", "rock sureño", "grunge", "post rock", "garage rock"]],
      ["punk", ["punk rock"]],
      ["indie", ["indie rock", "indie pop"]],
      ["", ["alternativa", "electrónica", "hip hop", "R&B", "música latina", "cantautor", "bandas sonoras", "clásica", "flamenco", "baladas", "acústica", "reggae", "blues", "folk", "country", "funk", "disco"]],
      ["pop", ["pop rock", "pop latino", "pop en español", "pop electrónico", "synthpop", "K-pop", "J-pop", "britpop", "dance pop", "dream pop", "pop punk"]],
      ["electrónica", ["drum and bass", "techno", "tech house", "deep house", "house", "dance", "trance", "jungle", "ambient", "dubstep", "synthwave", "eurodance", "electro house", "trip hop", "downtempo", "rave", "eurohouse", "lo-fi", "minimal techno", "breakbeat", "eurotechno", "techno industrial", "club house"]],
      ["hip hop", ["rap", "trap", "gangsta rap"]],
      ["soul", ["neo soul"]],
      ["jazz", ["jazz fusión", "bebop", "jazz funk", "swing", "big band", "acid jazz", "smooth jazz"]],
      ["música latina", ["reguetón", "salsa", "merengue", "bachata", "tango", "cumbia", "samba", "bolero", "ranchera", "bossa nova", "dembow", "mariachi"]],
      ["clásica", ["música de cámara", "ópera", "sinfonías", "sonatas"]],
      ["folk", ["folk rock", "música celta"]],
      ["flamenco", ["rumba flamenca", "flamenco fusión"]]
    ];
    const synonyms=[
      ["heavy metal", ["metal", "heavy", "metal pesado", "heavy rock"]],
      ["metal progresivo", ["progressive metal", "prog metal"]],
      ["metal sinfónico", ["symphonic metal"]],
      ["metal alternativo", ["alternative metal", "alt metal"]],
      ["thrash metal", ["thrash", "trash metal"]],
      ["nu metal", ["nü metal", "new metal"]],
      ["metal gótico", ["gothic metal"]],
      ["death metal melódico", ["melodic death metal", "melodeath"]],
      ["rock clásico", ["classic rock"]],
      ["hard rock", ["rock duro"]],
      ["rock alternativo", ["alternative rock", "alt rock", "alternrock"]],
      ["rock progresivo", ["prog rock", "progressive rock"]],
      ["rock en español", ["spanish rock", "rock español", "rock en castellano"]],
      ["rock latino", ["latin rock"]],
      ["rock psicodélico", ["psychedelic rock", "psych rock"]],
      ["rock and roll", ["rock & roll", "rock n roll"]],
      ["rock sinfónico", ["symphonic rock"]],
      ["rock gótico", ["gothic rock"]],
      ["rock sureño", ["southern rock"]],
      ["indie rock", ["rock indie"]],
      ["indie pop", ["pop indie"]],
      ["alternativa", ["alternative", "alternativo", "música alternativa"]],
      ["pop rock", ["rock pop", "pop/rock", "rock/pop"]],
      ["pop latino", ["latin pop"]],
      ["pop en español", ["spanish pop", "pop español"]],
      ["pop electrónico", ["electropop", "electronic pop"]],
      ["synthpop", ["synth pop"]],
      ["pop punk", ["punk pop"]],
      ["electrónica", ["electronic", "electronica", "electronic music", "EDM", "música electrónica", "electro"]],
      ["drum and bass", ["drum & bass", "drum n bass", "DnB", "D&B"]],
      ["techno", ["tecno"]],
      ["hip hop", ["hip hop/rap", "rap/hip hop"]],
      ["gangsta rap", ["gangsta"]],
      ["R&B", ["rnb", "rhythm and blues", "rhythm & blues", "r&b/soul", "r and b"]],
      ["jazz fusión", ["jazz fusion", "fusion jazz"]],
      ["música latina", ["latin", "latino", "latina", "latin music"]],
      ["reguetón", ["reggaeton", "reggaetón", "reggeton"]],
      ["cantautor", ["singer songwriter", "canción de autor", "cantautores"]],
      ["bandas sonoras", ["banda sonora", "soundtrack", "soundtracks", "OST", "BSO", "film score", "original score", "original motion picture soundtrack"]],
      ["clásica", ["classical", "classical music", "música clásica", "clásico", "clasica"]],
      ["música de cámara", ["chamber music"]],
      ["sinfonías", ["symphony", "sinfonía"]],
      ["sonatas", ["sonata"]],
      ["música celta", ["celtic", "celta"]],
      ["baladas", ["ballad", "balada", "ballads"]],
      ["acústica", ["acoustic", "acústico"]]
    ];
    const scenes=[
      ["intro", "aside-dedicate", "Esta es para ti.", ""],
      ["play", "aside-tap", "¿La reconoces?", ""],
      ["short", "aside-room", "Hazle un hueco a esta.", ""],
      ["intro", "aside-nohint", "Esta vez, sin pistas.", ""],
      ["short", "aside-nod", "Sí. Esta.", ""],
      ["joke", "aside-applause", "Los aplausos, para luego.", ""],
      ["short", "aside-listen", "Escucha esto.", ""],
      ["play", "aside-test", "A ver qué te parece.", ""],
      ["intro", "aside-wager", "Aquí va mi apuesta.", ""],
      ["joke", "aside-breath", "¿Yo? Hoy vengo a hacer los coros.", ""],
      ["short", "aside-close", "Cerquita. Así.", ""],
      ["play", "aside-pardon", "¿Me dejas poner una más?", ""],
      ["intro", "aside-pocket", "Me guardaba esta.", ""],
      ["short", "aside-full", "Y ahora, música.", ""],
      ["play", "aside-opinion", "Me interesa tu veredicto.", ""],
      ["joke", "aside-curtain", "Con permiso. Me quito.", ""],
      ["intro", "aside-ear", "Esta, al oído.", ""],
      ["short", "aside-alone", "Os dejo a solas.", ""],
      ["play", "aside-trust", "¿Te fías de mí?", ""],
      ["intro", "aside-first", "Me hacía ilusión ponértela.", ""],
      ["detail", "page-coffee", "En lo que dura esta canción da tiempo a poner la cafetera, preparar dos tazas y tener una de esas conversaciones que empiezan con «¿tú tienes un minuto?». Bueno, a empezar la conversación. Porque luego, por mucho que dure la canción, nos vamos a quedar sin tiempo.", "coffee"],
      ["play", "page-light", "Me gusta esa hora en la que van quedando cada vez menos ventanas encendidas. Siempre me pregunto qué estará haciendo la persona que apague la última. Oye, igual está esperando a que termine una canción. Por si acaso, esta también va para ella.", "dark"],
      ["play", "page-bus", "A veces, en el autobús, alguien lleva los auriculares puestos y va moviendo los labios. A mí me entran unas ganas tremendas de saber qué canción será. Sobre todo si en un momento dado deja de cantar, coge aire y levanta un dedo. Ahí viene la buena.", ""],
      ["intro", "page-post", "Lo bonito de dedicar una canción por la radio es la duda. ¿La estará escuchando? ¿Habrá puesto la radio a tiempo? Yo, por si acaso, voy a dedicar esta a quien haya llegado justo ahora. Mira qué bien. Por una vez sabemos seguro que ha llegado.", ""],
      ["joke", "page-friend", "Siempre hay alguien que te dice que conoce un atajo para llegar antes. A mí me gustaría conocer a alguien que supiera el camino exacto para que, al llegar a la puerta de casa, se acabara justo la canción. Eso sí que sería un buen navegador.", ""],
      ["intro", "page-record", "¿Te acuerdas de grabar canciones de la radio? Un dedo en el botón de pausa, esperando a que el de la radio se callara de una vez. Y luego, con el tiempo, hasta te aprendías la frase que se había colado al principio. Bueno, esta te la dejo limpia.", "intro"],
      ["play", "page-four", "Antes de mandarle una canción a alguien, ¿la escuchas entera otra vez? A mí me parece de lo más curioso. Te la sabes de memoria, pero en cuanto piensas en la persona que va a recibirla, te da por escucharla como si fuera la primera vez.", ""],
      ["intro", "host-tapeletter", "A ver, una cinta de noventa. Cuarenta y cinco minutos por cara. Te pasabas la tarde entera eligiendo canciones y al final te quedaban dos minutos y medio para meter una de cuatro. ¿Y sabes lo peor? Que era justo la que le querías dedicar.", "close"],
      ["play", "host-send", "Cuando alguien te manda una canción y a los diez segundos te pregunta si te ha gustado, ¿qué haces? Yo esperaría. Al menos lo que dure la canción. Y si me gusta mucho, el doble. Que hay cosas que se contestan mejor después de escucharlas dos veces.", "close"],
      ["play", "host-memory", "Hay gente con la que llevas años sin hablar y de pronto oyes una canción y sabes exactamente a quién se la mandarías. Incluso sabes lo que te va a contestar. Me gusta pensar que en cualquier momento, al otro lado, alguien puede estar haciendo lo mismo.", "close"],
      ["play", "host-quiet", "Hay una prueba que me gusta hacer con los discos. Ponerlos muy, muy bajito. Tanto que, si te pones a pasar las páginas de un libro, ya te pierdes la mitad. Lo curioso es descubrir qué parte de la canción se empeña en llegar hasta ti.", "music"],
      ["play", "host-finish", "A mí me gusta mucho fijarme en cómo se despiden las canciones. Hay finales que te dejan un instante esperando otra nota y otros en los que sabes perfectamente cuándo va a caer la última. Voy a hacer una cosa. Me guardo la opinión y escuchamos.", "music"],
      ["play", "host-pocket", "Una pregunta de tienda de discos. Entras a buscar una canción y la persona que está detrás del mostrador te pide que la tararees. ¿Por dónde empezarías? Hay veces que te sale de maravilla un trocito minúsculo de la mitad y del principio no te acuerdas ni por casualidad.", "music"],
      ["joke", "host-seat", "En los conciertos siempre hay alguien que dice que se ve estupendamente desde el fondo. Luego da un pasito. Otro pasito. Y cuando te quieres dar cuenta, se ha metido entre el cantante y el batería. Bueno, pues aquí en primera fila te he dejado un hueco.", "fun"],
      ["joke", "host-check", "Yo creo que la prueba de sonido de un concierto debería incluir un momento para el público. A ver, los de la derecha, ¿se oye? Los de la izquierda, ¿bien? Y los dos de atrás que habéis venido a contaros las vacaciones, ¿os molesta mucho la música?", "fun"],
      ["joke", "host-flat", "Para montar un grupo en un piso hay que empezar por elegir bien a los vecinos. El de abajo, a la batería. El de arriba, al bajo. Los de los lados, a los coros. Ya tienes la banda. Lo que no tienes es a quién venderle la entrada.", "fun"],
      ["intro", "host-soft", "A veces, en una casa, alguien pone música en la otra punta y te llega un poquito por el pasillo. Te acercas para oír mejor y acabas ahí, de pie, apoyado en el marco de la puerta, hasta que se acaba la canción. Me gusta mucho esa imagen.", "night"],
      ["intro", "host-window", "Imagínate un viaje en tren, junto a la ventanilla. Hay un camino que va todo el rato al lado de las vías y de pronto se separa. A mí, en ese punto, me entran ganas de saber adónde va el camino. Voy a dejarte un rato mirando por la ventana.", "night"],
      ["play", "host-lamp", "Hay ratos en los que apetece estar con alguien que pueda guardar silencio sin preguntarte si te pasa algo. Si hoy es uno de esos ratos, a mí me parece un plan estupendo. Te dejo la música puesta y me quedo aquí al lado.", "night"]
    ];
    const jokes=[
      ["el karaoke", "El karaoke empieza con «yo no canto» y acaba con «pásame el otro micro, que este no va»."],
      ["la letra", "La forma más rápida de aprenderte una letra es cantarla mal delante de quien se la sabe."],
      ["aparcar con música", "Qué misterio, el volumen del coche. Lo bajas para aparcar y, oye, ves mejor."],
      ["el triángulo", "El instrumento más difícil de tocar es el triángulo. Te despistas un segundo y has ido para nada."],
      ["los coros", "Hay quien se sabe toda la letra y quien entra con una seguridad tremenda en la última sílaba."],
      ["los bises", "Me hace gracia cuando un grupo se despide y deja todas las guitarras en el escenario. Algo me dice que vuelven."],
      ["cantar a dúo", "Qué bonito, cantar a dúo en el coche. Hasta que el del disco se equivoca justo donde tú te sabes la letra."],
      ["la batería imaginaria", "Ten cuidado con la batería imaginaria. Como la montes mal, vas a estar dando al mismo plato toda la canción."],
      ["pedir una canción", "Hay una frase que da miedo en cualquier cabina. ¿Me pones una que hace así?"],
      ["las palmas", "En un concierto, dar palmas es fácil. Lo difícil es decidir quién tiene autoridad para dejar de darlas."],
      ["los auriculares", "Llevar un auricular en cada oreja y que alguien te pregunte si estás escuchando algo. Ahora, a ti."],
      ["tocar en un grupo", "¿Te apetece montar un grupo? Tú pones el local de ensayo y yo les digo a mis padres que ya tengo trabajo."],
      ["cantar en la ducha", "En la ducha se canta mejor por la acústica. Y porque si el público se pone pesado, cierras la mampara."],
      ["adivinar canciones", "¿Adivinar una canción en tres segundos? Eso es fácil. Lo difícil es acordarte de cómo se llama."],
      ["la canción del verano", "Hay canciones del verano que se quedan en la cabeza hasta febrero. Y luego encima te renuevan el contrato."],
      ["grabar un concierto", "¿Cuándo se ven los vídeos que grabamos en los conciertos? Cuando el móvil dice que no le queda espacio."],
      ["el final del disco", "¿Sabes cuándo te has aprendido de verdad un disco? Cuando acaba una canción y ya estás cantando la que iba después."],
      ["ritmo en la cocina", "La diferencia entre fregar y hacer percusión es dejar el plato en el escurreplatos justo a tiempo."],
      ["las listas de madrugada", "«Una más y a dormir». Qué buen nombre para una lista de cuatro horas."],
      ["el volumen de noche", "Si ya duermen todos, el solo de batería se hace con las cejas."],
      ["el silencio nocturno", "A estas horas, abrir una bolsa de patatas es dar un concierto."],
      ["las alarmas", "Quien inventó el botón de repetir seguro que tenía un despertador con muy buena música."]
    ];
    const hooks=[
      [["heavy", "metal", "thrash", "metalcore", "deathcore"], ["A ver si despertamos esa vena heavy que llevas dentro.", "¿Tienes a mano la guitarra imaginaria? Pues afina, que sales.", "Si llevas el pelo largo, hoy tiene trabajo. Y si no, se hace lo que se puede.", "La camiseta negra vale. La de estar por casa también.", "Hay que ir calentando el cuello. Con cariño, que luego vienen los lunes.", "Vamos a ver si ese salón tiene madera de festival.", "Que se vaya preparando la batería de los dedos en la mesa."]],
      [["rock", "punk", "rockabilly", "grunge"], ["La escoba hace de guitarra. La correa corre de tu cuenta.", "¿Tenías planes para esa rodilla? Tengo una propuesta para que lleve el ritmo.", "En primera fila queda sitio. Justo entre los dos altavoces."]],
      [["pop", "synthpop", "britpop"], ["A ver qué se te pega antes, la melodía o las ganas de cantarla.", "¿Tienes un cepillo del pelo a mano? Pues ya tienes micro.", "Igual se te queda una de estas dando vueltas hasta mañana. A ver cuál."]],
      [["rap", "hip hop", "trap"], ["Yo dejo las rimas en manos de profesionales.", "A ver cuánto aguanta esa cabeza sin marcar el ritmo."]],
      [["dance", "disco", "electronica", "electronic", "house", "techno", "edm", "trance", "eurodance", "drum and bass", "dubstep", "breakbeat", "rave", "jungle"], ["La pista de baile empieza justo donde tienes los pies.", "Vamos a probar si se puede bailar de cintura para arriba. Por si estás en el sofá."]],
      [["salsa", "bachata", "latino", "latina", "regueton", "reggaeton", "cumbia", "merengue", "rumba", "tango", "samba", "dembow", "bolero"], ["Si no te sabes los pasos, inventa. Nadie está puntuando.", "Si bailas a solas, te toca decidir quién lleva a quién."]],
      [["jazz", "swing", "blues", "soul", "funk", "r b", "bebop", "big band"], ["¿Te imaginas la radio en un club pequeño? Te guardo una mesa.", "¿Chasqueas con la derecha o con la izquierda? Es por ir ensayando."]],
      [["flamenco", "flamenca"], ["A ver quién se atreve a entrar con las palmas.", "Hoy el mejor sitio para escucharlo igual es una silla de enea."]],
      [["clasica", "classical", "opera", "musica de camara", "sinfonias", "sonatas"], ["Hoy te dejo la batuta. Con un lápiz nos apañamos.", "Aquí se puede aplaudir cuando a uno le apetezca."]],
      [["indie", "alternativo", "alternativa", "alternative"], ["Si ya conocías esta selección antes que yo, hoy te toca presumir.", "Primera fila en un festival imaginario. Y sin hacer cola para las pulseras."]],
      [["bandas sonoras", "banda sonora", "soundtrack"], ["Si la vida tuviera títulos de crédito, ¿con qué música saldría tu nombre?", "Palomitas a mano. Hoy la película te la imaginas tú."]],
      [["cantautor", "folk", "acustica", "celta"], ["Imagínate un concierto en una librería. Tú tienes sitio entre poesía y novela.", "¿Y si acercamos un poco las sillas?"]],
      [["country"], ["Por aquí pasa una carretera larguísima aunque te quedes en casa.", "Las botas son opcionales. Con las zapatillas de andar por casa vale."]],
      [["ambient", "downtempo", "lo fi", "trip hop", "reggae", "bossa nova"], ["A ver si conseguimos que el reloj se quite las zapatillas de correr.", "¿Qué tal se te da no hacer absolutamente nada durante un rato?"]]
    ];
    const stories=[
      {"artist": "Mecano", "title": "", "fact": "¿Sabes quién compró doscientas copias de Hoy no me puedo levantar? Los tres de Mecano. Ana y los hermanos Cano se encargaron de llevar el disco de emisora en emisora.", "sourceUrl": "https://los40.com/2026/08/19/mecano-compro-200-copias-de-hoy-no-me-puedo-levantar-para-convencer-a-las-radios-ana-torroja-cuenta-los-origenes-del-grupo/", "sourceTitle": "LOS40 · Ana Torroja cuenta los orígenes de Mecano"},
      {"artist": "Estopa", "title": "", "fact": "La primera canción que recuerdan haber hecho los hermanos de Estopa iba de un marinero. Se llamaba El ballenero y ni siquiera llegó a colarse en su primera maqueta.", "sourceUrl": "https://los40.com/2024/06/10/estopa-desvela-cual-fue-su-primera-cancion-y-sale-a-la-luz-25-anos-despues-asi-suena-el-ballenero/", "sourceTitle": "LOS40 · Estopa desvela cuál fue su primera canción"},
      {"artist": "La Oreja de Van Gogh", "title": "", "fact": "En un descanso de la grabación, los de La Oreja de Van Gogh pusieron la tele. Echaban Los Goonies. Empezaron a jugar con los nombres de la peli y de ahí salió El viaje de Copperpot.", "sourceUrl": "https://los40.com/los40/2021/04/21/los40classic/1618998275_568834.html", "sourceTitle": "LOS40 Classic · La playa y El viaje de Copperpot"},
      {"artist": "Amaral", "title": "", "fact": "La Marta de Marta, Sebas, Guille y los demás era amiga de Eva Amaral desde los quince años. Y sí, aquella llamada ocurrió de verdad. A Eva la pilló en un hotel de Santiago de Chile.", "sourceUrl": "https://los40.com/los40/2021/01/28/los40classic/1611848638_346888.html", "sourceTitle": "LOS40 Classic · Marta, Sebas, Guille y los demás"},
      {"artist": "Héroes del Silencio", "title": "", "fact": "¿Qué tienen en común Héroes del Silencio y Roxy Music? Un guitarrista, Phil Manzanera. Tocaba con los británicos y produjo el segundo disco de los de Zaragoza, Senderos de traición.", "sourceUrl": "https://los40.com/los40/2021/01/19/los40classic/1611051632_218155.html", "sourceTitle": "LOS40 Classic · Entre dos tierras y el salto internacional de Héroes del Silencio"},
      {"artist": "Joan Manuel Serrat", "title": "", "fact": "Joan Manuel Serrat compuso buena parte de su disco Mediterráneo en un hotelito de Calella de Palafrugell. Cada día, desde la habitación de la segunda planta, tenía el mar delante.", "sourceUrl": "https://elpais.com/especiales/2021/serrat-y-el-pueblo-donde-nacio-mediterraneo/", "sourceTitle": "El País · Volvemos con Serrat al pueblo donde nació Mediterráneo"},
      {"artist": "Los Secretos", "title": "", "fact": "Álvaro Urquijo, de Los Secretos, le hizo creer al mánager de Sabina que ya había avanzado con Por el bulevar de los sueños rotos. Cuando le pidió oírla, compuso la música en tres horas.", "sourceUrl": "https://los40.com/los40/2022/05/11/los40classic/1652277775_950125.html", "sourceTitle": "LOS40 Classic · Álvaro Urquijo recuerda cómo nació Por el bulevar de los sueños rotos"},
      {"artist": "Alaska y Dinarama", "title": "", "fact": "Cuentan que Carlos Berlanga escribió en la isla griega de Miconos la letra de A quién le importa, de Alaska y Dinarama. Y al pie dejó dos palabras más. Éxito seguro.", "sourceUrl": "https://los40.com/2026/03/20/40-anos-a-quien-le-importa-la-cancion-de-alaska-y-dinarama-escrita-en-grecia-como-exito-seguro/", "sourceTitle": "LOS40 Classic · A quién le importa, la canción de Alaska y Dinarama escrita en Grecia"},
      {"artist": "Joaquín Sabina", "title": "", "fact": "Esa ronquera que se oye en el disco 19 días y 500 noches fue una petición expresa de Joaquín Sabina. Les pidió a los técnicos que le dejaran la voz tal cual.", "sourceUrl": "https://los40.com/los40/2019/10/16/los40classic/1571217764_494044.html", "sourceTitle": "LOS40 Classic · 23 años de 19 días y 500 noches"},
      {"artist": "Radio Futura", "title": "", "fact": "Diecinueve canciones en el homenaje a Radio Futura de 2004 y ni rastro de Enamorado de la moda juvenil. Una banda había llegado a grabarla, pero los hermanos Auserón vetaron la versión.", "sourceUrl": "https://elpais.com/elpais/2019/10/15/icon/1571140447_639375.html", "sourceTitle": "El País · El misterio de Enamorado de la moda juvenil"},
      {"artist": "Shakira", "title": "", "fact": "Cuando Shakira llamó a su discográfica para que incluyera Hips Don’t Lie en el álbum, había un pequeño inconveniente. El disco ya estaba en las tiendas. Pidió que volvieran a editarlo.", "sourceUrl": "https://los40.com/2026/09/30/20-anos-de-hips-dont-lie-el-exito-de-shakira-cambio-las-reglas-del-pop-global-estuvo-a-punto-de-no-existir/", "sourceTitle": "LOS40 · 20 años de Hips Don’t Lie"},
      {"artist": "Bad Bunny", "title": "", "fact": "Antes de llamarse Bad Bunny, el cantante probó con El Conejo y luego con El Conejo Malo. Todo por una foto de perfil en la que salía de pequeño disfrazado de conejo.", "sourceUrl": "https://los40.com/los40/2020/01/09/musica/1578580825_783592.html", "sourceTitle": "LOS40 · ¿Por qué Bad Bunny se llama Bad Bunny?"},
      {"artist": "The Beatles", "title": "", "fact": "Imagínate Yesterday de los Beatles con otro título. Durante una temporada, mientras Paul McCartney le daba vueltas a la letra, la llamó Scrambled Eggs. Vamos, huevos revueltos.", "sourceUrl": "https://www.paulmccartney.com/news/paul-celebrates-50th-london-show-and-yesterday-anniversary", "sourceTitle": "Paul McCartney · Paul celebrates 50th London show and Yesterday"},
      {"artist": "ABBA", "title": "", "fact": "Cuando ABBA entró en el estudio con dos de sus canciones más famosas, Fernando todavía se llamaba Tango. ¿Y Dancing Queen? Aquella llevaba el nombre provisional de Boogaloo.", "sourceUrl": "https://abbasite.com/articles/dancing-queen/", "sourceTitle": "ABBA · In Focus, Dancing Queen"},
      {"artist": "Pink Floyd", "title": "", "fact": "Para que sonara el dinero al principio de Money, Nick Mason, el batería de Pink Floyd, se puso a hacer agujeros en viejos peniques. Luego los ensartó en cuerdas para hacerlos tintinear.", "sourceUrl": "https://www.loudersound.com/music/tracks-singles/pink-floyd-money", "sourceTitle": "Louder · Money by Pink Floyd, the story behind the song"},
      {"artist": "Billie Eilish", "title": "", "fact": "Hay un trocito de Sídney en Bad Guy. Billie Eilish grabó la señal sonora de un semáforo para peatones y su hermano Finneas acabó metiéndola en el estribillo.", "sourceUrl": "https://www.theguardian.com/music/2020/jan/28/billie-eilishs-grammy-award-winning-bad-guy-samples-australian-pedestrian-crossing", "sourceTitle": "The Guardian · The familiar Sydney sound spliced into Billie Eilish’s Bad Guy"},
      {"artist": "Soda Stereo", "title": "", "fact": "Soda Stereo grabó tres versiones de De música ligera. Contaba Charly Alberti que probaron la segunda y la tercera por experimentar un poco. La que oyes en el disco es la primera.", "sourceUrl": "https://www.infobae.com/teleshow/infoshow/2020/08/07/10-composiciones-unicas-hits-historicos-y-una-gira-maratonica-los-secretos-de-cancion-animal-el-disco-mas-popular-de-soda-stereo/", "sourceTitle": "Infobae · Los secretos de Canción animal, el disco de Soda Stereo"},
      {"artist": "Rosalía", "title": "", "fact": "Esa especie de sirena que suena en Malamente es Rosalía hablando. El Guincho la grabó mientras improvisaba y después le bajó el tono a la grabación.", "sourceUrl": "https://jenesaispop.com/2018/11/26/347849/rosalia-contesta-en-instagram-al-analisis-de-el-mal-querer-de-jaime-altozano/", "sourceTitle": "Jenesaispop · Rosalía responde al análisis de El mal querer de Jaime Altozano"},
      {"artist": "Michael Jackson", "title": "", "fact": "A Quincy Jones le parecía que a la introducción de Billie Jean le sobraban unos cuantos compases. Michael Jackson le explicó que esa era justo la parte que le hacía bailar. Se quedó entera.", "sourceUrl": "https://au.rollingstone.com/music/music-news/thriller-how-michael-jackson-and-quincy-jones-made-the-bestselling-album-of-all-time-2180/", "sourceTitle": "Rolling Stone · Cómo hicieron Thriller Michael Jackson y Quincy Jones"},
      {"artist": "Dua Lipa", "title": "", "fact": "El productor de Dua Lipa, Koz, llevaba años buscando un sintetizador que por fin encontró en Tokio. Al llegar a Toronto lo enchufó y lo primero que tocó acabó convirtiéndose en Levitating.", "sourceUrl": "https://songexploder.net/transcripts/dua-lipa-transcript.pdf#page=2", "sourceTitle": "Song Exploder · Dua Lipa, Levitating"},
      {"artist": "Kate Bush", "title": "", "fact": "Running Up That Hill se iba a llamar A Deal with God, un trato con Dios. Kate Bush cambió el título cuando le advirtieron de que algunas radios podían negarse a ponerla.", "sourceUrl": "https://www.classicpopmag.com/features/classic-album/hounds-love-kate-bush-classic-album/", "sourceTitle": "Classic Pop · Hounds of Love, de Kate Bush"},
      {"artist": "Prince", "title": "", "fact": "La última noche de mezclas de When Doves Cry, Prince fue quitando cosas de la canción. ¿Lo último que sacó? El bajo. Y así, sin bajo, salió el disco.", "sourceUrl": "https://www.musicradar.com/news/prince-when-doves-cry-no-bass", "sourceTitle": "MusicRadar · Por qué Prince quitó el bajo de When Doves Cry"},
      {"artist": "Nirvana", "title": "", "fact": "El título de Smells Like Teen Spirit, de Nirvana, salió de una pintada de Kathleen Hanna en casa de Kurt Cobain. Y por si te lo preguntabas, Teen Spirit era un desodorante.", "sourceUrl": "https://loudwire.com/bikini-kill-kathleen-hanna-nirvana-smells-like-teen-spirit-title/", "sourceTitle": "Loudwire · Kathleen Hanna recuerda cómo surgió el título de Smells Like Teen Spirit"},
      {"artist": "Natalia Lafourcade", "title": "", "fact": "Natalia Lafourcade quería que Hasta la raíz le recordase a casa. Le propuso a Leonel García que tocara un huapango en la guitarra. De ahí salió ese vaivén tan mexicano.", "sourceUrl": "https://songexploder.net/transcripts/natalia-lafourcade-transcript.pdf#page=1", "sourceTitle": "Song Exploder · Natalia Lafourcade, Hasta la raíz"},
      {"artist": "The Police", "title": "", "fact": "En Roxanne, de The Police, a los cuatro segundos suena un piano y se oye una risa. Sting se había sentado sin querer en las teclas. Y ahí se quedó la toma.", "sourceUrl": "https://www.musicradar.com/artists/its-a-piano-chord-but-i-played-it-with-my-arse-i-was-singing-and-i-just-wanted-a-rest-and-the-piano-lid-was-open-so-i-sat-and-i-played-that-chord-the-polices-classic-breakthrough-hit-with-the-ultimate-bum-note", "sourceTitle": "MusicRadar · Sting recuerda el acorde accidental de Roxanne"},
      {"artist": "Café Tacvba", "title": "", "fact": "En Café Tacvba tenían pensado que Rubén cantara Eres. Al productor, Gustavo Santaolalla, le gustaba más cómo le quedaba a Meme, el teclista que la había escrito. Esa es la voz que llegó al disco.", "sourceUrl": "https://es.rollingstone.com/arg-cafe-tacvba-cuatro-caminos-20-anos/", "sourceTitle": "Rolling Stone · Nueve claves de Cuatro caminos, de Café Tacvba"},
      {"artist": "Maná", "title": "", "fact": "La primera vez que Carlos Santana llamó a Fher, el cantante de Maná le colgó. Pensaba que alguien le estaba gastando una broma. De aquella colaboración saldría Corazón espinado.", "sourceUrl": "https://los40.com/los40/2020/03/03/los40classic/1583232670_539970.html", "sourceTitle": "LOS40 Classic · La anécdota de Carlos Santana con Fher de Maná"},
      {"artist": "Daft Punk", "title": "", "fact": "Thomas Bangalter, de Daft Punk, le pidió a Nile Rodgers que se llevara una guitarra muy concreta al estudio para grabar Get Lucky. Esa que suena en el disco es de metacrilato.", "sourceUrl": "https://www.musicradar.com/news/daft-punk-nile-rodgers-get-lucky", "sourceTitle": "MusicRadar · La petición de Daft Punk a Nile Rodgers para grabar Get Lucky"},
      {"artist": "Taylor Swift", "title": "", "fact": "Taylor Swift suele dejar una grabadora en marcha cuando compone con Max Martin y Shellback. A veces vuelven un par de minutos atrás para rescatar una sola nota de la improvisación.", "sourceUrl": "https://www.musicradar.com/artists/wait-wait-wait-wait-what-did-you-say-two-minutes-ago-that-second-note-was-better-in-that-can-we-go-back-run-it-back-what-did-you-say-there-taylor-swift-explains-her-stream-of-consciousness-songwriting-sessions-with-max-martin-and-shellback", "sourceTitle": "MusicRadar · Taylor Swift explica cómo compone con Max Martin y Shellback"},
      {"artist": "Queen", "title": "", "fact": "¿Cómo haces que unas cuantas palmas suenen a estadio entero? En We Will Rock You, Brian May, de Queen, desfasó un poco las grabaciones. Así da la sensación de que hay gente a distintas distancias.", "sourceUrl": "https://freshairarchive.org/segments/fresh-airs-summer-music-interviews-queen-guitarist-brian-may", "sourceTitle": "NPR, Fresh Air · Entrevista con Brian May, guitarrista de Queen"},
      {"artist": "AC/DC", "title": "", "fact": "La campana de Hells Bells, de AC/DC, pesaba más de una tonelada. Y para que sonara todavía más grave, pusieron la cinta de la grabación a la mitad de velocidad.", "sourceUrl": "https://belltrust.co.uk/taylors-tales-ac-dc-bell/", "sourceTitle": "Loughborough Bellfoundry Trust · La campana de AC/DC"},
      {"artist": "Coldplay", "title": "", "fact": "Para el vídeo de Yellow, Coldplay había contratado a una treintena de extras. Se pasaron el día esperando a que dejara de llover. Al final los mandaron a casa y Chris Martin se paseó solo por la playa.", "sourceUrl": "https://los40.com/los40/2023/05/22/los40classic/1684767094_641816.html", "sourceTitle": "LOS40 Classic · Coldplay y el rodaje inesperado de Yellow"},
      {"demo": "d1", "fact": "La luz del patio dura justo un minuto. Y en ese minuto caben ochenta y cuatro pulsos. El gato de la portada no parece tener intención de contarlos."},
      {"demo": "d2", "fact": "Kilómetro azul va a ciento ocho pulsaciones por minuto. Y el viaje se nos acaba antes del minuto. A ver dónde nos da tiempo a llegar."},
      {"demo": "d3", "fact": "De los tres temas de muestra, Sal en el aire es el que lleva el pulso más rápido. Ciento veintidós por minuto."}
    ];

    const clamp=(n,lo,hi)=>Math.max(lo,Math.min(hi,n));
    const text=x=>typeof x==='string' ? x.replace(/[\s\p{C}]+/gu,' ').trim():'';
    const fold=x=>text(x).normalize('NFD').replace(/\p{M}+/gu,'').toLowerCase();
    const words=x=>fold(x).replace(/[^\p{L}\p{N}]+/gu,' ').trim();
    const key=x=>words(x).replaceAll(' ','');
    const blocked=/(?:[a-z][a-z0-9+.-]*:\/\/|(?:^|\s)[/\\]|[A-Z]:\\|[<>]|(?:api[-_]?key|token|password|secret|access_token)\s*[:=]|(?:sk-|[a-z0-9_-]{48})[a-z0-9_-]{12,}|[\w.-]+@\w+\.\w+)/i;
    const useful=x=>x&&!blocked.test(x)&&!empty.has(key(x));
    const shorten=(s,n)=>s.length<=n?s:s.slice(0,n).replace(/[\ud800-\udbff]$/,'').replace(/ +\S{1,15}$/,'').trim();
    function label(x,n=60) {
        const name=text(x).replace(/\.(aiff?|wav|m4[ap]|aac|mp3|flac|ogg|opus|alac|wma|webm|mp4)$/i,'').replaceAll('_',' ');
        return useful(name)&&!/^sin t[ií]tulo$|^untitled$|^pista \d+$/i.test(name)?shorten(name,n):'';
    }
    const names=new Map(), families=new Map();
    for(const tag of numeric)if(tag)names.set(key(tag),tag);
    for(const [root,tags] of branches){
        if(root)names.set(key(root),root);
        for(const tag of tags){
            names.set(key(tag),tag);
            if(root)families.set(tag,root);
        }
    }
    for(const [tag,aliases] of synonyms)for(const alt of aliases)names.set(key(alt),tag);

    function family(value) {
        if(Array.isArray(value))value=value.join(';');
        if(typeof value!=='string'||value.length>1024||blocked.test(value)||/^n\/a$/i.test(value.trim()))return '';
        if(value.includes('/')&&!value.includes(';')&&names.has(key(value)))return names.get(key(value));
        for(const item of value.split(/[;/|,\0]+/)){
            let part=text(item),number='';
            const parsed=part.match(/^(?:\((\d{1,3})\)\s*(.*)|#?(\d{1,3}))$/);
            if(parsed){
                number=numeric[Number(parsed[1]||parsed[3])]||'';
                part=text(parsed[2]);
                if(!part||part.startsWith('(')){if(number)return number;continue;}
            }
            if(part.length<=48&&useful(part)&&!part.includes(':')&&/\p{L}/u.test(part))
                return names.get(key(part))||number||part.toLowerCase();
            if(number)return number;
        }
        return '';
    }
    function rootOf(tag) {
        if(families.has(tag))return families.get(tag);
        if(/\b(?:metal|deathcore|metalcore)\b/.test(tag))return 'heavy metal';
        if(/\b(?:house|techno|electro)\b/.test(tag))return 'electrónica';
        return tag.match(/\b(?:rock|jazz|pop|indie|folk|punk)\b/)?.[0]||tag;
    }
    const parent=genre=>rootOf(family(genre));
    const pulses=['ritmo tranquilo','medio tiempo','ritmo intenso'];
    function pulseOf(t){
        if(pulses.includes(t.pulse))return t.pulse;
        const e=Number(t.energy),b=Number(t.deckBpm||t.measuredBpm);
        if(e>0&&e<=1)return pulses[e<.36?0:e>=.62?2:1];
        if(b>=35&&b<=300)return pulses[b<94?0:b>=120?2:1];
        return '';
    }
    function shuffle(values,rnd){
        for(let i=values.length-1;i>0;i--){
            const j=Math.floor(rnd()*(i+1));
            [values[i],values[j]]=[values[j],values[i]];
        }
        return values;
    }
    function collect(items,property){
        const groups=new Map();
        for(const t of items){
            const name=property(t);
            if(!groups.has(name))groups.set(name,[]);
            groups.get(name).push(t);
        }
        return groups;
    }
    function prepare(tracks,options){
        const seen=new Set(),albums=new Map(),prepared=[];
        const overrides=options.overrides||{};
        for(const t of tracks){
            if(!t||!t.id||seen.has(t.id))continue;
            seen.add(t.id);
            const artist=words(label(t.artist,180)),album=words(label(t.album,180));
            const record=album&&artist?artist+'\n'+album:'';
            const manual=Object.hasOwn(overrides,t.id);
            const genre=family(manual?overrides[t.id]:t.genre);
            if(genre&&record){
                if(!albums.has(record))albums.set(record,genre);
                else if(albums.get(record)!==genre)albums.set(record,'');
            }
            prepared.push({id:t.id,artist:artist||'\n'+t.id,genre,pulse:pulseOf(t),record,manual});
        }
        // Solo se rellena una etiqueta cuando el disco completo da una indicación unánime.
        for(const t of prepared)if(!t.manual&&!t.genre&&t.record)t.genre=albums.get(t.record)||'';
        return prepared;
    }
    const diverse=songs=>songs.length>1&&songs.some(t=>t.artist!==songs[0].artist);
    function groupsFor(tracks,mode,wanted){
        const out=[],spare=[];
        function group(label,reason,songs){
            if(!songs.length)return;
            if(songs.length>1||label===wanted)out.push({label,reason,songs});
            else spare.push(...songs);
        }
        if(mode==='energy')spare.push(...tracks);
        else for(const [broad,list] of collect(tracks,t=>rootOf(t.genre))){
            if(!broad){spare.push(...list);continue;}
            if(broad===wanted){group(broad,'genre',list);continue;}
            if(list.every(t=>t.genre===list[0].genre)){group(list[0].genre,'genre',list);continue;}
            const separated=[],rest=[];
            for(const [tag,subset] of collect(list,t=>t.genre)){
                if(tag===wanted)group(tag,'genre',subset);
                else if(tag!==broad&&diverse(subset))separated.push([tag,subset]);
                else rest.push(...subset);
            }
            if(rest.length&&!diverse(rest)&&separated.length){
                separated.sort((a,b)=>b[1].length-a[1].length);
                rest.push(...separated.pop()[1]);
            }
            group(broad,'genre',rest);
            for(const [tag,subset] of separated)group(tag,'genre',subset);
        }
        // En modo mixto, el pulso permite rescatar un género ocupado por un solo músico.
        if(mode==='mix'||mode==='blend'||mode==='energy'){
            const portable=out.filter(g=>g.label!==wanted&&!diverse(g.songs));
            const all=spare.concat(...portable.map(g=>g.songs));
            const taken=new Set();
            for(const [pulse,tracks] of collect(all,t=>t.pulse)){
                if(pulse&&(diverse(tracks)||mode==='energy'&&tracks.length>1)){
                    group(pulse,'pulse',tracks);
                    for(const t of tracks)taken.add(t.id);
                }
            }
            for(const g of portable){
                g.songs=g.songs.filter(t=>!taken.has(t.id));
                if(g.songs.length===1)spare.push(g.songs.pop());
            }
            const left=spare.filter(t=>!taken.has(t.id));
            spare.length=0;
            for(const [pulse,tracks] of collect(left,t=>t.pulse)){
                if(pulse&&tracks.length>1)group(pulse,'pulse',tracks);
                else spare.push(...tracks);
            }
        }
        if(spare.length)out.push({label:'mezcla libre',reason:'mix',songs:spare});
        return out.filter(g=>g.songs.length);
    }
    // Cola de prioridad compartida por géneros e intérpretes. Evita ordenar toda
    // la biblioteca al elegir cada canción. Se extrae primero el mayor remanente.
    class Pool {
        constructor(){this.items=[];}
        get length(){return this.items.length;}
        better(a,b){return a.left>b.left||a.left===b.left&&a.tie>b.tie;}
        put(x){
            const list=this.items;
            let i=list.length;
            while(i>0){
                const p=(i-1)>>1;
                if(!this.better(x,list[p]))break;
                list[i]=list[p];i=p;
            }
            list[i]=x;
        }
        take(){
            const list=this.items,first=list[0],last=list.pop();
            if(!list.length)return first;
            let pos=0;
            while(pos*2+1<list.length){
                let i=pos*2+1;
                if(i+1<list.length&&this.better(list[i+1],list[i]))i++;
                if(!this.better(list[i],last))break;
                list[pos]=list[i];pos=i;
            }
            list[pos]=last;
            return first;
        }
    }
    function portions(n,size,rnd){
        if(n<4)return [n];
        if(size){
            const m=clamp(Math.round(n/size),Math.ceil(n/8),Math.floor(n/2));
            return shuffle(Array.from({length:m},(_,i)=>Math.floor(n/m)+(i<n%m?1:0)),rnd);
        }
        const lens=[];
        while(n>0){
            let next=n<=3?n:2+Math.floor(rnd()*(Math.min(n,5)-1));
            if(n-next===1)next--;
            lens.push(next);n-=next;
        }
        return lens;
    }
    function artistPiles(songs,rnd){
        const pool=new Pool();
        for(const [name,list] of collect(songs,t=>t.artist))
            pool.put({name,list:shuffle(list,rnd),left:list.length,tie:rnd()});
        return pool;
    }
    function selectSong(g,recent,remainingInBlock,boundary,rnd){
        const candidates=[];
        const n=Math.min(9,g.artists.length);
        for(let i=0;i<n;i++)candidates.push(g.artists.take());
        let chosen=null,best=-Infinity;
        for(const pile of candidates){
            const distance=recent.lastIndexOf(pile.name);
            // Las repeticiones inmediatas pesan más que la separación entre dos visitas.
            // Cuando un artista ocupa la mitad de los huecos conviene usarlo ya.
            const pressure=pile.left*2>=g.total?80:0;
            const prev=distance===recent.length-1&&distance!==-1?200:distance<0?0:Math.max(1,9-recent.length+distance)*3;
            const seam=remainingInBlock===1&&pile.name===boundary?100:0;
            const cost=pressure+5*pile.left/candidates[0].left-prev-seam+rnd();
            if(cost>best){best=cost;chosen=pile;}
        }
        const track=chosen.list.pop();
        g.total--;chosen.left--;chosen.tie=rnd();
        for(const pile of candidates)if(pile.left)g.artists.put(pile);
        recent.push(track.artist);
        if(recent.length>8)recent.shift();
        return track;
    }
    function plan(tracks,options={}){
        const rnd=Math.random,mode=options.blockMode||'style';
        const wanted=mode==='energy'?text(options.preferred):family(options.preferred);
        const size=options.blockSize?clamp(Math.round(+options.blockSize)||3,2,8):0;
        const groups=groupsFor(prepare(tracks||[],options),mode,wanted);
        const ready=new Pool(),order=[],ids=[],blocks=[],recent=[];
        let last=null;
        for(const g of groups){
            g.total=g.songs.length;
            g.sizes=portions(g.total,size,rnd);
            g.left=g.sizes.length;
            g.tie=g.reason==='mix'?-1:rnd();
            g.artists=artistPiles(g.songs,rnd);
            if(wanted&&wanted===g.label){
                order.push({g,count:g.sizes.pop()});g.left--;last=g;
            }else ready.put(g);
        }
        while(ready.length||last?.left){
            const g=ready.length?ready.take():last;
            if(g!==last&&last?.left){last.tie=rnd();ready.put(last);}
            order.push({g,count:g.sizes.pop()});g.left--;last=g;
        }
        for(const [i,{g,count}] of order.entries()){
            const next=order[i+1]?.g;
            const boundary=next&&next!==g&&next.artists.length===1?next.artists.items[0].name:'';
            const start=ids.length;
            for(let j=0;j<count;j++){
                const t=selectSong(g,recent,count-j,boundary,rnd);
                ids.push(t.id);
            }
            blocks.push({start,count,label:g.label,reason:g.reason});
        }
        return {ids,blocks};
    }
    function choices(tracks,options={}){
        const counts=new Map();
        for(const song of prepare(tracks||[],options)){
            const names=options.blockMode==='energy'?[song.pulse]:[song.genre,rootOf(song.genre)];
            for(const name of new Set(names))if(name)counts.set(name,(counts.get(name)||0)+1);
        }
        return [...counts].filter(x=>x[1]>=2).sort((a,b)=>b[1]-a[1]||a[0].localeCompare(b[0],'es'))
            .map(([label,count])=>({label,count}));
    }

    // Distribuir ciclos completos en la sesión. Una lista de 21 temas
    // recibe dos arcos de 10/11, sin una coda aislada de un solo tema.
    function contour(i,total){
        const x=((i+.5)*Math.ceil(total/20)/Math.max(1,total))%1;
        if(x<.2)return ['Apertura',.24+x*.95];
        if(x<.45)return ['Subida',.43+(x-.2)*1.50];
        if(x<.65)return ['Cima',.82+.13*Math.sin((x-.45)*Math.PI/.2)];
        if(x<.8)return ['Respiro',.65-(x-.65)*1.45];
        return ['Cierre',.46+.18*Math.sin((x-.8)*Math.PI/.2)-.95*(x-.8)];
    }
    function sessionProfile(t,{overrides,measuredTempo}){
        const tag=family(overrides?.[t.id]||t.genre),group=rootOf(tag);
        let energy=Number(t.energy),bpm=Number(t.deckBpm||t.measuredBpm||measuredTempo?.get(t.id));
        if(!(bpm>=35&&bpm<=300))bpm=0;
        if(!(energy>0&&energy<=1)){
            // En streaming a menudo solo hay etiquetas, sin medida acústica.
            // Si tampoco hay estilo, la falta de información es neutral.
            const style=fold(tag+' '+group);
            const guess=/ambient|downtempo|balada|lo fi|acustic|clasica|cantautor/.test(style) ? .20 :
                /heavy|metal|punk|hard rock|hardcore|techno|rave|drum and bass/.test(style) ? .86 :
                /folk|jazz|blues|soul|bossa nova|reggae/.test(style) ? .34 :
                /house|electro|dance|disco|rock|trance|funk|salsa/.test(style) ? .69 : .50;
            const pulse=pulses.indexOf(t.pulse);
            energy=pulse>=0?[.23,.48,.80][pulse]:bpm ? .74*clamp((bpm-60)/96,0,1)+.26*guess : guess;
        }
        return {id:t.id,artist:words(label(t.artist,180)).split(/ (?:feat|ft|featuring) /)[0],
          group,energy,bpm};
    }
    // Edición acotada de la cola. Los intercambios conservan duplicados,
    // las posiciones forzadas por el oyente y todo lo que ya ha sonado.
    // Esta función solo lee metadatos en memoria, nunca solicita audio.
    function arrange(ids,tracks,start,count,pins,options={},random=Math.random){
        const total=ids.length,profiles=new Map(),recent=[];
        function profile(i){
            const id=ids[i];
            if(!profiles.has(id))profiles.set(id,sessionProfile(tracks.get(id)||{id},options));
            return profiles.get(id);
        }
        for(let i=Math.max(0,start-4);i<start;i++)recent.push(profile(i));
        const end=Math.min(start+count,total);
        for(let i=start;i<end;i++){
            if(!pins.has(i)){
                const [phase,target]=contour(i,total),prev=recent.at(-1);
                const run=prev?.group&&recent.slice(-3).length===3&&recent.slice(-3).every(t=>t.group===prev.group);
                const boundary=i>0&&phase!==contour(i-1,total)[0];
                let best=Infinity,chosen=i;
                // 64 candidatos bastan para buscar afinidad y evitan un
                // recorrido cuadrático en bibliotecas de miles de temas.
                for(let j=i;j<Math.min(total,i+64);j++){
                    if(pins.has(j))continue;
                    const next=profile(j);
                    let cost=2.8*Math.abs(next.energy-target)+.48*random();
                    if(prev){
                        cost+=(boundary ? .25 : .62)*Math.abs(next.energy-prev.energy);
                        if(next.id===prev.id)cost+=8;
                        if(next.artist){
                            if(next.artist===prev.artist)cost+=4;
                            else if(recent.some(t=>t.artist===next.artist))cost+=.62;
                        }
                        if(next.group&&next.group===prev.group)cost+=boundary||run ? .34 : -.34;
                        if(prev.bpm&&next.bpm){
                            const d=Math.abs(Math.log2(prev.bpm/next.bpm));
                            // Un pulso a medio o doble tempo es compatible.
                            cost+=Math.min(1,Math.abs(d-Math.round(d))*3)*(boundary ? .22 : .67);
                        }
                    }
                    // Guardar también un hueco razonable antes de una petición.
                    if(pins.has(i+1)&&next.artist&&profile(i+1).artist===next.artist)cost+=2;
                    if(cost<best){chosen=j;best=cost}
                }
                [ids[i],ids[chosen]]=[ids[chosen],ids[i]];
            }
            recent.push(profile(i));if(recent.length>4)recent.shift();
        }
        return ids;
    }


    // Mismo criterio acústico que Pulse.java. Los ataques se estiman en tres
    // bandas cada 10 ms. El volumen absoluto apenas influye en la categoría.
    // El tempo es aproximado. Se devuelve cero cuando no hay un pulso fiable.
    function analyse(pcm,rate=44100){
        const unknown={bpm:0,energy:0,pulse:''};
        if(!pcm||!Number.isFinite(rate)||rate<8000||rate>384000||pcm.length<4*rate)return unknown;
        const n=Math.min(900,Math.floor(pcm.length*100/rate));
        const count=Math.floor(rate*n/100);
        const offset=Math.min(Math.max(0,pcm.length-count),Math.round(Math.min(rate*35,pcm.length*.25)));
        const pow=Array.from({length:3},()=>new Float64Array(n));
        const a=hz=>1-Math.exp(-2*Math.PI*hz/rate);
        const dcRate=a(24),loRate=a(155),hiRate=a(2450);
        let dc=0,lo=0,hi=0,start=0;
        for(let i=0;i<n;i++){
            const to=Math.floor((i+1)*rate/100);
            let low=0,mid=0,air=0;
            for(let j=start;j<to;j++){
                let x=pcm[offset+j];
                x=Number.isFinite(x)?clamp(x,-1,1):0;
                dc+=dcRate*(x-dc);x-=dc;
                lo+=loRate*(x-lo);hi+=hiRate*(x-hi);
                low+=lo*lo;mid+=(hi-lo)*(hi-lo);air+=(x-hi)*(x-hi);
            }
            const frames=to-start;
            pow[0][i]=low/frames;pow[1][i]=mid/frames;pow[2][i]=air/frames;start=to;
        }
        const avg=arr=>arr.reduce((s,v)=>s+v,0)/n;
        const rms=pow.map(b=>Math.sqrt(avg(b)));
        const total=rms.reduce((s,v)=>s+v*v,0);
        if(total<1e-9)return unknown;
        const env=new Float64Array(n);
        for(let k=0;k<3;k++){
            const p=pow[k],floor=rms[k]*.13+1e-9;
            const weight=[.46,.28,.26][k]*Math.min(1,12*rms[k]/Math.sqrt(total));
            for(let i=6;i<n;i++){
                const now=Math.sqrt((p[i]+p[i-1])*.5);
                const before=Math.sqrt((p[i-2]+p[i-3]+p[i-4]+p[i-5])*.25);
                if(now>before)env[i]+=weight*Math.min(1.7,Math.log((now+floor)/(before+floor)));
            }
        }
        const brightness=rms[2]/Math.sqrt(total),mean=avg(env);
        const power=env.reduce((s,v)=>s+v*v,0)/n;
        const threshold=Math.max(.14,1.25*Math.sqrt(power));
        let active=0,peaks=0;
        for(let i=0;i<n;i++)if(pow[0][i]+pow[1][i]+pow[2][i]>total*.004)active++;
        for(let i=6;i<n-1;i++){
            if(env[i]>=threshold&&env[i]>=env[i-1]&&env[i]>env[i+1]){peaks++;i+=7;}
        }
        if(active<Math.min(n/4,120)&&peaks<5)return unknown;
        if(power<.001)return {bpm:0,energy:.1,pulse:pulses[0]};
        const smooth=new Float64Array(n),correlation=new Float64Array(370);
        for(let i=1;i<n-1;i++)smooth[i]=(.25*env[i-1]+.5*env[i]+.25*env[i+1])-mean;
        for(let lag=29;lag<correlation.length;lag++){
            let ab=0,aa=0,bb=0;
            for(let i=lag;i<n;i++){
                const x=smooth[i],y=smooth[i-lag];
                ab+=x*y;aa+=x*x;bb+=y*y;
            }
            correlation[lag]=ab/(Math.sqrt(aa*bb)+1e-12);
        }
        const near=i=>Math.max(correlation[i-1],correlation[i],correlation[i+1]);
        let period=0,best=0;
        for(let lag=31;lag<=120;lag++){
            const score=.64*correlation[lag]+.23*near(lag*2)+.13*near(lag*3);
            if(score>best){best=score;period=lag;}
        }
        const density=peaks*100/n;
        if(period===0||best<.24){
            const i=density<1.9&&brightness<.31?0:density>5.6&&brightness>.29?2:1;
            return {bpm:0,energy:[.23,.48,.8][i],pulse:pulses[i]};
        }
        // El pico más alto a veces abarca dos o tres golpes seguidos.
        for(const multiple of [3,2]){
            if(period<31*multiple)continue;
            let unit=Math.floor(period/multiple);
            if(correlation[unit+1]>correlation[unit])unit++;
            if(correlation[unit]>=.8*best&&density>=.68*100/unit){period=unit;break;}
        }
        const peak=correlation[period],left=correlation[period-1],right=correlation[period+1];
        const fraction=clamp(.5*(left-right)/(left-2*peak+right||1),-.5,.5);
        const tempo=6000/(period+fraction);
        const drive=tempo+clamp((density-2.5)*3,-5,12)+clamp((brightness-.18)*22,-3,6);
        const energy=Math.round(1000*clamp((drive-58)/100,.04,1))/1000;
        return {bpm:Math.round(tempo),energy,pulse:pulses[energy<.36?0:energy>=.62?2:1]};
    }


    const sentence=x=>!x||/[.?!…]$/.test(x)?x:x+'.';
    const cap=x=>x.charAt(0).toUpperCase()+x.slice(1);
    const same=(a,b)=>a&&b&&fold(a)===fold(b);
    const lengthOf=n=>n<=8?'short':n<38?'medium':'long';
    const count=x=>['','una','dos','tres','cuatro','cinco','seis','siete','ocho','nueve','diez'][x]||String(x);
    const info={
        close:'Habla de tú a tú, con confianza y sin exagerar la familiaridad.',
        night:'Habla con calma. Evita las exclamaciones.',
        fun:'El humor seco es opcional. Si bromeas, evita hacerlo a costa del oyente.',
        music:'Elige un detalle musical concreto y explica por qué te interesa.'
    };
    const goals={
        welcome:'Abre el micro a media conversación y da paso a la música.',
        intro:'Da paso a la canción con una frase coloquial y sin leer una ficha.',
        short:'Un guiño muy corto. Deja hablar a la música.',
        link:'Conecta la canción anterior con la nueva usando solo el punto en común del guion.',
        detail:'Destaca el detalle del guion. Evita inventar créditos o describir un sonido que no hayas escuchado.',
        joke:'Cuenta una broma cotidiana. Cierra con el remate sin explicarlo.',
        callback:'Relaciona las canciones sin recuperar un chiste anterior.',
        story:'Cuenta exclusivamente el dato contrastado de la ficha. Respeta nombres y cifras.',
        station:'Cuela el nombre de la emisora entre dos frases, como de pasada.',
        play:'Juega con una palabra del título o con el contraste entre dos temas.',
        dedication:'Conserva las palabras de la dedicatoria y evita añadir relaciones o nombres.',
        block:'Presenta la tanda por el estilo o el ritmo anunciado. Mantén el número de canciones si se menciona.'
    };
    const editions=[
        [/\b(live at|live in|live from|en directo|en vivo)\b|^live$/,'Aquí pone «en directo». Siempre me da por buscar a esa persona del público que se sabe todo, hasta las pausas.'],
        [/\b(acoustic|acustico|acustica|unplugged)\b/,'Versión acústica. Me intriga saber qué echarías de menos y qué preferirías dejar tal cual.'],
        [/\b(radio edit|radio version|version radio)\b/,'Versión para radio. Menos mal, por un momento he pensado que nos habíamos equivocado de sitio.'],
        [/\b(remix|remezcla)\b/,'Una remezcla. Y una duda. ¿Cuánto hay que cambiar una canción para que empiece a ser otra?'],
        [/^(version )?instrumental$/,'Versión instrumental. Me quito de en medio para que siga siéndolo.'],
        [/\b(demo|maqueta)\b/,'Esta viene marcada como maqueta. ¿Te ha pasado alguna vez que prefieres el borrador?']
    ];
    const titles=[
        [/\b(lluvia|llueve|rain|rainy|storm|tormenta)\b/,'¿Tú también le buscas el ritmo a los limpiaparabrisas?'],
        [/\b(kilometros?|carretera|road|highway|drive|viaje)\b/,'A ver cuánto tarda el intermitente en meterse en la canción.'],
        [/\b(mar|playa|olas|ocean|sea|beach|sal en el aire)\b/,'Solo con el título ya tengo arena en las zapatillas.'],
        [/\b(luz|luces|lights?|sol|sun|amanecer)\b/,'¿A ti qué luz te pide ese título? ¿La de una farola o la que entra por la persiana?'],
        [/\b(azul|verde|rojo|blue|red|yellow|rosa|negro|black|white|blanco)\b/,'A ver si al acabar le pondrías a la canción el mismo color que lleva en el título.'],
        [/\b(ciudad|calle|city|barrio|street|avenida)\b/,'Ya me imagino los títulos de crédito pasando por las ventanillas de un autobús.'],
        [/\b(amor|love|corazon|heart|besos?|kiss)\b/,'Dedicársela a alguien con ese título sin escucharla antes… eso sí que es arriesgarse.'],
        [/\b(baila|bailar|baile|dance|dancing)\b/,'Bailar solo con los hombros también cuenta.'],
        [/\b(invierno|frio|winter|cold|nieve|snow)\b/,'Solo de leer el título me apetece agarrar una taza calentita con las dos manos.'],
        [/\b(casa|home|hogar)\b/,'Hay canciones que son de cocina y otras que piden salón. ¿Dónde pondrías esta?']
    ];
    const pulseStory={
        'ritmo tranquilo':'Hay un momento precioso cuando llegas a casa y te quedan unos segundos de canción en los auriculares. Tienes la llave en la mano y, en vez de abrir, te esperas. Bueno, pues las que vienen ahora van un poco a ese ritmo. Sin ninguna prisa.',
        'medio tiempo':'Un pie ya está marcando el ritmo. El otro dice que él ha venido a tomarse algo, que le han prometido una silla y que no piensa moverse de ahí. Vamos a darles un ratito a medio tiempo y a ver en qué queda la cosa.',
        'ritmo intenso':'Hay canciones que cambian la forma de andar. Vas de paseo, empiezas a seguir el ritmo y en un descuido le estás pidiendo paso a un ciclista. Bueno, pues a las que vienen ahora les he notado cierta prisa. Yo iría dejando sitio.'
    };
    function storyFor(song,recent){
        if(!song)return null;
        return stories.find(row=>{
            if(recent.some(x=>x.fact===row.fact||x.script===row.fact))return false;
            if(row.demo)return song.src==='demo'&&row.demo===song.id;
            return row.sourceUrl.startsWith('https://')&&same(row.artist,song.artist)&&(!row.title||same(row.title,song.title));
        });
    }
    function genreHooks(tag) {
        const description=' '+words(tag)+' ';
        return hooks.find(([variants])=>variants.some(v=>description.includes(' '+v+' ')))?.[1]||[];
    }
    function blockLines(block,add,artist,title,credit,style,listener,previous,story) {
        const n=block.count,tag=label(block.label,48);
        const reason=block.reason||(pulses.includes(tag)?'pulse':tag==='mezcla libre'?'mix':'genre');
        const mix=!tag||reason==='mix',pulse=reason==='pulse',many=count(n)+(n===1?' canción':' canciones');
        const topic=mix?'':pulse?(tag==='medio tiempo'?' a medio tiempo':' con '+tag):' de '+tag;
        const group=cap(many)+topic;
        const open=artist?' Abre '+sentence(artist):title?' Empieza '+sentence(title):'';
        const marker=mix?'Mezcla libre':cap(tag);
        const describe=(form,line,weight,extra)=>add('block',form,line,weight,extra);
        describe('count',group+'.',2);
        describe('brief',marker+'.'+open,1);
        describe('pause',marker+'. Me quedo a escuchar.',1);
        if(n===1){
            if(credit)describe('single-credit','Me apetecía poner esta aquí. '+credit,5);
            if(artist)describe('single-artist','Una parada en '+sentence(artist),4);
            if(title)describe('single-title',title,3);
            describe('single-gift','Te guardaba una sorpresa.',2);
        }
        if(n>1){
            describe('no-mic',group+'. Y yo, un rato sin meter baza.',2);
            describe('together',group+', del tirón.'+open,3);
            describe('break',marker+'. '+cap(many)+'. Nos vemos a la vuelta.',1);
            if(credit)describe('open-credit','La primera es '+sentence(credit)+(n===2?' Luego va otra':' Luego van '+count(n-1)+' más')+topic+'.',2);
            if(listener)describe('private',listener+', te he guardado '+many+topic+'.'+open,3);
            if(mix){
                describe('cross','¿Y si por un rato nos saltamos el orden? '+cap(many)+' que me apetecía poner juntas.'+open,2);
                describe('tape','¿Tú también le ponías nombre a las cintas que grababas? Había quien hasta se curraba la portada. Luego las metías todas en la misma caja y acababas reconociéndolas por el color del boli con el que habías escrito los títulos. Para estas canciones me pido el azul.',2);
            }else if(pulse){
                if(pulseStory[tag])describe('pulse-'+tag,pulseStory[tag],3);
                const image=tag===pulses[0]?'El reloj se queda fuera.':tag===pulses[1]?'Sin correr, pero con ganas.':'A ver cuánto aguantas sin mover un pie.';
                describe('pace',image+' '+group+'.'+open,4);
            }else{
                const details=genreHooks(tag);
                details.forEach((hook,i)=>{
                    if(style==='night'&&i>0)return;
                    describe('genre-'+tag+'-'+i,i%2?group+'. '+hook:hook+' '+group+'.',style==='fun'?8:4);
                });
                if(rootOf(tag)==='heavy metal'){
                    describe('heavy','Vamos a despertar tu lado más heavy. '+group+'.'+open,8);
                    describe('heavy-neck','Me he propuesto despertar tu lado más heavy sin que mañana tengas que explicarle al fisio cómo te has hecho eso en el cuello. Empezamos marcando el ritmo con un dedo y luego ya vamos viendo. '+group+'.',style==='fun'?8:3);
                }
                if(previous&&previous.label&&previous.label!==tag&&previous.reason==='genre'&&label(previous.label)){
                    describe('turn','Se queda atrás el rato de '+sentence(label(previous.label))+' Cambiamos de tercio. '+group+'.'+open,3);
                }
                describe('record-shop','En las tiendas de discos siempre acabo en la misma letra. Hoy me he propuesto hacer algo distinto. Buscar un rato de '+sentence(tag)+' Y elegir '+many+' que me gustaría que escuchases una detrás de otra, sin pararnos por el camino.'+open,2);
                describe('thread','Tengo una pequeña manía con las listas. Pongo dos canciones juntas y al cabo de un par de escuchas ya no me imagino la primera sin la segunda. Hoy voy a probar con '+many+' de '+sentence(tag)+' A ver si pasa lo mismo.',2);
                if(style==='night')describe('gentle','Cierro la puerta del estudio. Nos quedamos con '+many+' de '+sentence(tag),5);
                if(style==='music')describe('compare','Una misma etiqueta puede esconder canciones muy distintas. '+group+'. A ver qué parentesco les encuentras.'+open,5);
            }
        }
        if(story)describe('file-'+story.fact.slice(0,20),group+'. '+story.fact,4,story);
    }

    function chooseLength(style,preference,recent,rnd,manual,song,block){
        if(preference==='short'||recent[0]?.interrupted)return 'short';
        const lengthy=preference==='long',last=recent[0]?.length;
        let quick=lengthy ? .12 : manual ? .14 : .29,full=lengthy ? .63 : manual ? .36 : block ? .25 : .20;
        if(!lengthy&&style==='night'){quick+=.08;full-=.04;}
        if(!lengthy&&!manual&&!block&&song.duration>0&&song.duration<90000)full=0;
        if(last==='long'){full=0;quick=lengthy ? .2 : .63;}
        if(last==='short')quick=recent[1]?.length==='short'?0:quick/3;
        if(last==='medium'&&recent[1]?.length==='medium'){quick+=.12;full+=full>0 ? .11 : 0;}
        if(recent.length>=5&&full>0&&!recent.slice(0,5).some(h=>h.length==='long'))full+=.21;
        const chance=rnd();
        return chance<full?'long':chance<full+quick?'short':'medium';
    }
    function weighted(list,value,rnd){
        const weights=list.map(value);
        let x=rnd()*weights.reduce((a,b)=>a+b,0);
        for(let i=0;i<list.length;i++){x-=weights[i];if(x<=0)return list[i];}
        return list.at(-1);
    }

    // Las exclusiones entre comillas se comprueban con texto normalizado.
    // Nunca se compila una expresión regular introducida por el usuario.
    function vetoes(soul){
        const result=new Set();
        const add=s=>{const term=words(s);if(term.length>=2&&term.length<=130)result.add(term)};
        const note=(typeof soul==='string'?soul.slice(0,1200):'')
            .replace(/["“«‘'][^"“”«»‘’'\n]{2,130}["”»’']/gu,phrase=>phrase.replace(/[;.!?]/g,' '));
        for(const part of note.split(/[\n;.!?]+/)){
            const clause=fold(part);
            const negative=clause.match(/\b(?:no|ni|nunca|jamas|evit(?:a|ar|e)|sin|omite|prohibid[ao]s?|nada de|cero|deja de)\b(.+)/);
            if(!negative)continue;
            const body=negative[1].split(/\b(?:pero|prefiero|en cambio|mejor di|sino)\b/)[0];
            const quotes=[...body.matchAll(/["“«‘']([^"“”«»‘’']{2,130})["”»’']/gu)];
            if(quotes.length)for(const match of quotes)add(match[1]);
            else{
                const literal=body.match(/\b(?:digas|decir|uses|usar|repitas|repetir|menciones|mencionar|utilices|utilizar|pronuncies|pronunciar|hables de|hablar de)\s+(?:nunca\s+)?(?:(?:la|las|el|los)\s+(?:palabras?|frases?|expresion(?:es)?|muletillas?|terminos?)\s*:?\s*)?(.+)$/u);
                if(literal)for(const item of literal[1].split(/,|\b(?:ni|o)\b/))add(item);
            }
        }
        return [...result];
    }
    // El texto de un título no es una coletilla. Solo comparamos la parte
    // que aporta el DJ, incluidas las aperturas y cierres de cada locución.
    function scriptRules(soul,history=[],tracks=[],variety){
        const banned=vetoes(soul),traits=soulTraits(soul);
        const names=[...new Set(tracks.filter(Boolean).flatMap(t=>[t.title,t.artist,t.album]).map(words))]
            .filter(name=>name.length>=4).sort((a,b)=>b.length-a.length);
        const plain=line=>{
            let s=' '+words(line)+' ';
            for(const name of names)s=s.replaceAll(' '+name+' ',' # ');
            return s.trim();
        };
        function blocked(line){
            const s=plain(line);
            return (traits.noQuestions&&/[¿?]/.test(line))||
                /\b(?:la|una|esta|mi|tu|nuestra|esa) barra\d*\b|\bbarra de (?:un )?bar\b|\b(?:desde|aqui en) (?:el|un|este) bar\b/.test(s)||
                banned.some(term=>(' '+s+' ').includes(' '+term+' '));
        }
        const full=new Set(),phrases=new Set(),edges=new Set();
        function patterns(line,remember){
            const normalized=words(line);
            if(!normalized)return false;
            if(remember)full.add(normalized);
            else if(full.has(normalized))return true;
            const parts=plain(line).split(' ');
            for(const side of [0,1]){
                for(let n=3;n<=Math.min(5,parts.length);n++){
                    const s=(side?parts.slice(-n):parts.slice(0,n)).join(' ');
                    if(s.includes('#'))break;
                    if(s.length<11)continue;
                    if(remember)edges.add(s);else if(edges.has(s))return true;
                    break;
                }
            }
            for(let i=4;i<parts.length;i++){
                const window=parts.slice(i-4,i+1).join(' ');
                if(window.includes('#'))continue;
                if(remember)phrases.add(window);else if(phrases.has(window))return true;
            }
            return false;
        }
        const depth=({fresh:32,save:1,balanced:10})[variety]||12;
        for(const line of history.slice(-depth))patterns(line?.script||line,true);
        return {blocked,echo:line=>patterns(line,false)};
    }

    // El DJ sin conexión solo ajusta la selección entre sus propios guiones.
    // El texto del perfil nunca se convierte en una línea para locutar.
    function soulTraits(soul){
        const raw=typeof soul==='string'?fold(soul.slice(0,1200)).replace(/["“”«»‘’']/gu,''):'';
        const negation=/\b(?:no|sin|nunca|ni|jamas|omite|evit(?:a|ar|e)|prohibid[ao]s?|nada de|cero)\b(?:\s+(?!(?:y|pero|con)\b)\w+){0,6}?\s+(?:brom\w*|chist\w*|humor|gracias|sarcasmo|ironia|pregunt\w*|historias?|anecdotas?|curiosidad(?:es)?|seri[oa]|sobri[oa]|larg[ao]s?|cort[ao]s?|breves?|calm\w*|energi\w*)\b/g;
        const avoided=raw.match(negation)?.join(' ')||'';
        const s=raw.replace(negation,' ');
        const noJokes=/\b(brom\w*|chist\w*|humor|gracias|sarcasmo|ironia)\b/.test(avoided)||/\b(seri[oa]|sobri[oa])\b/.test(s);
        const noQuestions=/\bpregunt\w*\b/.test(avoided);
        const noStories=/\b(historias?|anecdotas?|curiosidad(?:es)?)\b/.test(avoided);
        const humour=!noJokes&&/\b(chist\w*|humor\w*|brom\w*|ironi\w*|sarcas\w*|gracios[oa]|divertid[oa])\b/.test(s);
        const stories=!noStories&&/\b(historias?|anecdotas?|curiosidad(?:es)?)\b/.test(s);
        const musical=/\b(meloman\w*|music[ao]s?|musical(?:es)?|discos?|album(?:es)?|guitarras?)\b/.test(s);
        const calm=/\b(nocturn\w*|tranquil\w*|calm\w*|seren\w*|intim\w*|pausad\w*|suave|relajad\w*|madrugada)\b/.test(s);
        const warm=/\b(cercan[oa]|cercania|complice|calid[oa]|calidez|amig[oa]|carinos[oa]|natural)\b/.test(s);
        const energy=/\b(energi\w*|marchos[oa]|animad[oa]|vital\w*|chispa)\b/.test(s);
        const quick=/\b(breves?|brevedad|concis[oa]|al grano|habla poco|pocas palabras|cort[ao]s?|una sola frase|una frase|sin enrollarte|no te enrolles)\b/.test(s)||/\blarg[ao]s?\b/.test(avoided);
        const full=/\b(extens[oa]s?|larg[ao]s?|explayate|enrollate|con detalle)\b/.test(s);
        const style=calm?'night':humour?'fun':warm?'close':musical?'music':'';
        const bias=stories?'stories':humour?'jokes':musical?'music':'';
        const length=quick?'short':full?'long':'';
        return {style,bias,length,noJokes,noQuestions,noStories,energy:energy&&!calm};
    }

    function makeSpot(song,before,after,options,history,rnd,index,manual,block,previous){
        const recent=history.slice(-32).reverse();
        const profile=soulTraits(options.soul);
        if(options.soul)options={...options,
            style:profile.style||(profile.noJokes&&options.style==='fun'?'close':options.style),
            bias:profile.bias||options.bias,
            length:options.length==='short'?'short':profile.length||options.length};
        const style=Object.hasOwn(info,options.style)?options.style:'close';
        const scripted=chooseLength(style,options.length,recent,rnd,manual,song,block);
        const artist=label(song.artist,54),title=label(song.title,76),album=label(song.album,64);
        const prior=label(before?.artist,54),oldTitle=label(before?.title,58),next=label(after?.artist,54);
        const credit=sentence(title?title+(artist?', de '+artist:''):artist);
        const name=label(options.listener,36),station=label(options.station,42)||'Ondia';
        const said=(v,k)=>v&&recent.slice(0,k).some(h=>!h.interrupted&&(' '+words(h.script)+' ').includes(' '+words(v)+' '));
        const listener=said(name,5)?'':name,address=listener?', '+listener:'';
        const nameOnCard=label(options.dedication,120);
        const story=!profile.noStories&&storyFor(song,recent);
        const hour=new Date().getHours(),night=hour<6||hour>=22,morning=hour>=6&&hour<12;
        const proposals=[];
        const rules=scriptRules(options.soul,history,[song,before,after],options.scriptVariety);
        function add(kind,form,raw,weight=1,source){
            if(profile.noJokes&&(['joke','callback','play'].includes(kind)||/^(?:genre-|pulse-|heavy-neck|dj-language|no-mic|door|press)/.test(form)))return;
            if(rules.blocked(raw))return;
            const script=sentence(text(raw));
            if(!script||script.length>425)return;
            const size=script.split(' ').length;
            if(size>60)return;
            const length=lengthOf(size);
            if(length==='long'&&recent[0]?.length==='long'||(options.length==='short'||recent[0]?.interrupted)&&length!=='short')return;
            proposals.push({kind,form,script,length,weight,fact:source?.fact||'',sourceUrl:source?.sourceUrl||'',sourceTitle:source?.sourceTitle||''});
        }
        if(block){
            blockLines(block,add,artist,title,credit,style,listener,previous,story);
        }else{
            if(!manual&&!before){
                add('welcome','tune','Aquí '+station+'. Ponte a gusto'+address+'. '+credit,3);
                if(night)add('welcome','lamp','Buenas noches'+address+'. Cerquita del micro para no despertar a nadie. '+credit,2);
                else add('welcome','press','Ya puedes soltar el botón'+address+'. De la música me encargo yo. '+credit,2);
            }
            if(credit){
                add('short','cut',credit,3);
                add('intro','present',manual?'Estábamos escuchando '+credit:'Te dejo con '+credit,2);
                if(title)add('intro','identify','Por si luego te preguntas cómo se llamaba. '+credit);
                if(artist&&title)add('intro','artist-first',artist+' con '+title,2);
                if(album&&!same(album,artist)){
                    if(same(album,title))add('detail','namesake','La canción y el disco se llaman igual. '+credit,3);
                    else{
                        add('detail','record','Por si luego quieres buscar el disco, se llama '+sentence(album)+' '+credit,2);
                        if(title)add('detail','sleeve','Me gusta ese momento de darle la vuelta a la carátula de un disco y leer los títulos. Hay uno que te llama la atención y vas a por él, aunque esté el último. Del disco '+album+' yo me he quedado con '+title,3);
                        if(title&&song.trackNumber>0&&song.trackNumber<100)add('detail','number','Si buscas '+title+' en '+album+', ve a la pista '+Math.floor(song.trackNumber)+'. Ahí la tienes.',3);
                    }
                }
            }
            if(story){
                add('story','file-'+story.fact.slice(0,20),story.fact,5,story);
                if(title)add('story','file-credit-'+story.fact.slice(0,20),story.fact+' '+(manual?'Y por aquí sonaba ':'Y ahora, ')+credit,2,story);
            }
            if(!said(station,4)){
                add('station','id','Aquí '+station+'. '+credit);
                add('station','on','Sigues en '+sentence(station)+' El próximo rato es tuyo. '+credit);
            }
            if(listener){
                add('dedication','address',listener+', esta es para ti. '+credit,2);
                add('dedication','question','A ver si te pillo por sorpresa'+address+'. '+credit);
            }
            if(nameOnCard&&!said(nameOnCard,14)){
                add('dedication','postcard',nameOnCard.split(' ').length<=4&&!/^(?:para|a|por|que|te|un|una|de) /i.test(nameOnCard)?'Esta va para '+sentence(nameOnCard):'Me han dejado una nota. «'+nameOnCard+'». '+credit,5);
            }
            if(!manual&&before){
                if(song.id===before.id)add('link','encore','¿Otra vez? Pues otra vez. Hay canciones que piden bis.',4);
                else if(same(artist,prior)){
                    if(same(album,before.album))add('link','album-stay','Ni siquiera hay que cambiar de disco. Seguimos en '+sentence(album)+' '+sentence(title),3);
                    add('link','double','¿Y si nos quedamos un poquito más con '+artist+'? '+sentence(title),2);
                }else if(prior&&artist){
                    if(same(title,oldTitle))add('link','twins','El título se queda. Cambiamos de '+prior+' a '+artist,6);
                    add('link','handover','De '+prior+' a '+artist+' en lo que dura esta frase.',3);
                    add('link','door','Me hace gracia pensar en el cambio de turno en esta radio. Imagínate que al abrirse la puerta del estudio se cruzasen '+prior+' y '+sentence(artist)+' A mí me encantaría oír esa conversación. Aunque igual se limitan a preguntar dónde está el café.',2);
                    if(title&&oldTitle&&!same(title,oldTitle))add('link','cinema','Si esto fuera un programa doble, en el cartel pondría '+oldTitle+' y '+title);
                }
                if(oldTitle)add('link','close','Dejo un segundo en el aire el nombre de la anterior. '+sentence(oldTitle)+' '+credit);
            }
            if(next&&artist&&!same(artist,next)&&!same(prior,next)){
                add('intro','hint',(manual?'Seguimos con ':'Ahora, ')+sentence(artist)+' Y luego tengo por aquí algo de '+next);
                add('play','tease','Te voy a dar una pista de lo que viene después. '+sentence(next)+' Hasta ahí puedo leer. '+credit);
            }
            if(title){
                const matches=words(title);
                for(const [i,[rx,line]] of titles.entries())if(rx.test(matches)){
                    add('play','topic-'+i,sentence(title)+' '+line,6);break;
                }
                const edition=fold(title).match(/(?:\(|\[| [–—-] )(.+?)(?:\)|\]|$)/)?.[1];
                if(edition)for(const [i,[rx,line]] of editions.entries())if(rx.test(words(edition))){
                    add('detail','version-'+i,line,7);break;
                }
                if(title.endsWith('?'))add('play','question',title+' La pregunta viene en el título. A ver si aparece la respuesta.',5);
                if(title.length<47)add('play','film','¿Qué escena de una película titularías '+title+'?');
            }
            if(!manual&&song.duration>0&&song.duration<=85000)add('detail','blink','Como te distraigas te la pierdes. Esta no llega al minuto y medio. '+credit,2);
            if(!manual&&song.duration>=420000)add('detail','long-track','Hay canciones que te piden sitio. A esta vamos a darle más de seis minutos. '+credit,3);
            if(manual)add('short','manual','Seguimos donde lo dejamos.',3);
            if(artist&&!same(artist,prior)&&recent.length>1){
                const heard=recent.slice(1,7).find(h=>!h.interrupted&&same(h.artist,artist)&&said(artist,6));
                if(heard){
                    if(same(heard.title,title))add('callback','return-song','A ver cuántas notas necesitas para reconocerla. Esta ya ha pasado por aquí.',3);
                    else add('callback','return-artist','¿A que te suena el nombre? Vuelve '+sentence(artist)+' '+sentence(title),2);
                }
            }
            for(const [kind,form,line,filter] of scenes){
                if(!filter||filter===style||filter==='dark'&&night||filter==='intro'&&!manual||filter==='coffee'&&!manual&&song.duration>=420000)
                    add(kind,form,line,filter===style?4:1);
            }
            for(const [i,[topic,line]] of jokes.entries())if(i<18||i<21&&night||i===21&&morning)add('joke','joke-'+topic,line);
            if(profile.energy){
                add('short','power','Venga, que esto arranca.',5);
                if(credit)add('intro','power-credit','¡Arriba! Que entra '+credit,5);
                add('intro','power-break','Venga, sacúdete un poco la rutina. Tienes lo que dure esta canción.',5);
            }
            if(style==='night'){
                add('intro','quiet',night?'A estas horas parece que la música la han puesto solo para ti. '+credit:'A veces apetece cerrar la puerta y escuchar una canción entera. '+credit,4);
                add('short','still','Me quedo a escuchar.',3);
            }else if(style==='music'){
                if(title)add('play','sequence','Si fuera tuyo el disco, ¿dónde pondrías '+title+'? ¿Abriendo o cerrando?',4);
                add('play','arrangement','A veces sigues una canción entera sin hacerle caso a la melodía. Prueba a seguir lo que hay detrás. '+credit,3);
            }else if(style==='fun'){
                add('joke','van','Un grupo de música es como un grupo de amigos. Al final, el que tiene furgoneta acaba en todas las fotos.',2);
                add('intro','dj-language','Iba a presentarla en inglés. He hecho una prueba y, por el bien de todos, lo dejamos aquí. '+credit,4);
            }else{
                add('intro','saved',manual?'Me alegro de estar escuchando esta contigo. '+credit:'Esta te la estaba guardando. '+credit,3);
                add('play','secret','Si al acabar quieres volver a ponerla, yo no se lo digo a nadie. '+credit,3);
            }
        }
        if(!proposals.length){
            for(const line of [title,artist,'Seguimos.','Música.','Adelante.','Te dejo escuchar.']){
                if(line)add(block?'block':'short','rescue',line);
            }
        }
        if(!proposals.length)return null;
        const seenScript=new Set(recent.map(h=>h.script));
        const seenForm=new Set(recent.slice(0,7).map(h=>h.form));
        const previousKind=recent[0]?.kind;
        let eligible=[],best=-Infinity;
        for(const candidate of proposals){
            const sameKind=previousKind===candidate.kind&&candidate.kind!=='block';
            const rank=(candidate.length===scripted?11:candidate.length==='medium'?6:candidate.length==='short'?4:2)
                -(seenScript.has(candidate.script)?40:rules.echo(candidate.script)?28:0)-(seenForm.has(candidate.form)?12:0)-(sameKind?12:0);
            if(rank>best){best=rank;eligible=[];}
            if(rank===best)eligible.push(candidate);
        }
        // Elige el recurso narrativo y después una de sus versiones. Así, añadir
        // veinte chistes no desplaza las historias, transiciones ni dedicatorias.
        const kinds=collect(eligible,x=>x.kind);
        const weights={block:1,story:style==='music'||options.bias==='stories'?42:19,welcome:20,
            dedication:nameOnCard?11:4,station:2,joke:style==='fun'?14:style==='night'?1:4,
            play:4,detail:style==='music'?11:5,short:3,intro:6,link:6,callback:5};
        if(options.bias==='humour'||options.bias==='jokes')weights.joke*=2;
        if(options.bias==='music')weights.detail*=2;
        for(const k of ['joke','callback','station','dedication','story']){
            if(recent.slice(0,k==='joke'&&style==='fun'?1:3).some(h=>h.kind===k))weights[k]*=.18;
        }
        const kind=weighted([...kinds.keys()],k=>weights[k]||1,rnd);
        const chosen=weighted(kinds.get(kind),x=>x.weight,rnd);
        const research=!profile.noStories&&!block&&!story&&artist&&song.src!=='demo'&&chosen.length!=='short'&&kind!=='dedication'&&
            !recent.slice(0,4).some(h=>h.research||h.kind==='story')&&rnd()<(options.bias==='stories' ? .62 : .28);
        const intent=[!options.soul&&info[style],goals[kind],profile.noJokes&&'Evita el humor y los chistes.',
            profile.noQuestions&&'Evita las preguntas.',profile.noStories&&'Sin anécdotas.'].filter(Boolean).join(' ');
        return {index,id:song.id,script:chosen.script,kind,intent,form:chosen.form,length:chosen.length,
            artist,title,fact:chosen.fact,sourceUrl:chosen.sourceUrl,sourceTitle:chosen.sourceTitle,research:!!research};
    }


    const session=(Math.random()*0x100000000)>>>0;
    function hash(s){
        let n=2166136261;
        for(let i=0;i<s.length;i++)n=Math.imul(n^s.charCodeAt(i),16777619);
        return n>>>0;
    }
    function dice(seed){
        let state=seed;
        return ()=>{
            state=(state+0x6d2b79f5)|0;
            let x=Math.imul(state^(state>>>15),1|state);
            x^=x+Math.imul(x^(x>>>7),x|61);
            return ((x^(x>>>14))>>>0)/4294967296;
        };
    }

    // El reloj usa la posición de la cola, no el número de solicitudes de
    // precarga. Repetir una consulta o cancelar una carga no consume un turno.
    function schedule(queue,startIndex=0,options={},history=[]){
        if(!Array.isArray(queue)||!queue.length||options.enabled===false)return [];
        const start=Math.max(-1,Math.trunc(+startIndex)||0);
        const past=Array.isArray(history)?history.filter(h=>h&&typeof h==='object').slice(-32):[];
        const planned=[],blocks=Array.isArray(options.blocks)?options.blocks:[];
        const interval=clamp(Math.trunc(+options.interval)||0,0,12);
        const random=options.mode==='random'||options.interval==='random';
        const fixed=!random&&interval>0&&options.mode!=='smart'&&options.mode!=='auto';
        const min=clamp(Math.trunc(+options.min)||2,1,12);
        const max=clamp(Math.trunc(+options.max)||5,min,12);
        const horizon=blocks.length?8:Math.max(8,random?max:fixed?interval:0);
        const end=Math.min(queue.length-1,start+horizon);
        if(start>=end)return [];
        const first=clamp(Math.trunc(+options.anchor)||0,0,Math.max(0,start));
        const seed=(Number(options.seed)>>>0||session)^hash(String(queue[first]?.id));
        const steps=dice(seed);
        const due=[];
        if(blocks.length){
            for(let j=0;j<blocks.length;j++){
                const index=blocks[j].start;
                if(index>end)break;
                if(index>start)due.push({index,block:blocks[j],previous:blocks[j-1]});
            }
        }else if(fixed){
            for(let index=start+1;index<=end;index++)if((index-first)%interval===0)due.push({index});
        }else{
            // Si el primer tema ya está sonando, la primera entrada automática
            // sirve de saludo entre el primero y el segundo. En aleatorio la
            // espera se sortea siempre dentro del intervalo elegido.
            const roll=()=>min+Math.floor(steps()*(max-min+1));
            let goal=random?roll():1,delay=0,since=0,duration=0,previousGap=0;
            for(let i=first;i<=end;i++){
                const current=queue[i],prior=queue[i-1];
                if(!current)continue;
                let speak=i===first&&start<0;
                if(i>first){
                    if(random||goal===1)speak=since>=goal;
                    else if(since>=2&&current.id!==prior?.id){
                        const familiar=same(prior?.artist,current.artist);
                        let threshold=familiar&&same(prior?.album,current.album)?4:familiar?3:2;
                        if(previousGap>0&&previousGap<=2)threshold++;
                        if(current.duration>0&&current.duration<45000)threshold++;
                        if(duration<150000)threshold++;
                        if(duration>=720000)threshold--;else threshold+=delay;
                        speak=since>=clamp(threshold,2,6);
                    }
                }
                if(speak){
                    if(i>start)due.push({index:i});
                    if(i!==first){
                        previousGap=since;duration=since=0;
                        if(random)goal=roll();
                        else {goal=0;delay=previousGap>=3?Math.floor(steps()*3):0;}
                    }
                }
                since++;
                duration+=current.duration>0?Math.min(3600000,Number(current.duration)):180000;
            }
        }
        const limit=clamp(Math.trunc(+options.maxSpots)||8,1,8);
        for(const {index,block,previous} of due){
            if(planned.length>=limit)break;
            const song=queue[index];
            if(!song)continue;
            const key=[index,song.id,queue[index-1]?.id,queue[index+1]?.id,...past.slice(-4).map(h=>h.form)].join('\0');
            const spot=makeSpot(song,queue[index-1],queue[index+1],options,past,dice(seed^hash(key)),index,false,block,previous);
            if(spot){planned.push(spot);past.push(spot);}
        }
        return planned;
    }
    function now(current,prev,next,options={},history=[]){
        const heard=Array.isArray(history)?history.filter(h=>h&&typeof h==='object'):[];
        return makeSpot(current||{},prev,next,options,heard,Math.random,options.index??-1,true);
    }
    const sources=Object.freeze(stories.map(s=>s.sourceUrl).filter(Boolean));
    const api=Object.freeze({sources,family,parent,choices,plan,schedule,now,analyse,soulTraits,scriptRules,vetoes,
        arrange,sessionMood:(i,n)=>n?contour(i,n)[0]:''});
    if(typeof module!=='undefined'&&module.exports)module.exports=api;
    if(typeof window!=='undefined')window.DJ=api;
})();

