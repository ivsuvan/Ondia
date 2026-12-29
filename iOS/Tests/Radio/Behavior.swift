import Foundation

@main struct Behavior {
    @MainActor static func wait(_ condition: () -> Bool) async -> Bool {
        for _ in 0..<400 {
            if condition() { return true }
            try? await Task.sleep(nanoseconds: 5_000_000)
        }
        return condition()
    }

    @MainActor private static func preview(_ radio: Radio, check: (Bool, String) -> Void) async {
        // La voz de Apple genera un VoiceItem local. El doble de AudioDeck permite
        // contar cuántas locuciones llegan al reproductor sin sintetizar sonido.
        radio.tryVoice()
        check(radio.testingVoice, "la prueba indica que está preparando la voz")
        radio.cancelVoiceTest()
        check(!radio.testingVoice && radio.voice == nil, "cancelar la preparación quita el indicador")

        radio.tryVoice()
        radio.tryVoice()
        let started = await wait { !radio.testingVoice && radio.voice != nil }
        check(started && radio.deck.spoken == 1 && radio.issue == nil, "solo se reproduce la última prueba de voz")
        radio.cancelVoiceTest()
        check(radio.voice == nil, "interrumpir una locución ya iniciada")
        radio.tryVoice()
        radio.stop()
        check(!radio.testingVoice && radio.voice == nil, "detener el reproductor cancela la prueba pendiente")
    }

    @MainActor private static func storage(_ sources: Sources, store: SourceStorage, check: (Bool, String) -> Void) async throws {
        // Tamaños distintos por categoría para detectar solapamientos en el monitor.
        func write(_ bytes: Int, in directory: URL) throws {
            try store.prepare(directory)
            try Data(repeating: 0, count: bytes).write(to: directory.appendingPathComponent("fixture"))
        }
        try write(13, in: store.imported)
        try write(17, in: store.artwork)
        try write(19, in: store.cache)
        try write(23, in: store.session)
        try write(29, in: store.offline)
        try write(31, in: store.lyrics)
        try write(37, in: Store.temp)
        check(await sources.importedBytes() == 30, "música importada y carátulas")
        check(await sources.cachedBytes() == 42, "caché persistente y precarga temporal")
        check(await sources.offlineBytes() == 29, "audio de viajes separado de la caché")
        check(await sources.lyricBytes() == 31, "letras guardadas")
        check(await Store.size(Store.temp) == 37, "espacio de las locuciones temporales")
        await sources.clearCache()
        check(await sources.cachedBytes() == 0, "vaciar caché libera las dos áreas")
        let imported = await sources.importedBytes()
        let offline = await sources.offlineBytes()
        let lyrics = await sources.lyricBytes()
        check(imported == 30 && offline == 29 && lyrics == 31, "vaciar caché conserva importaciones, viajes y letras")
        try write(41, in: store.cache)
        await sources.setCache(enabled: false)
        check(await sources.cachedBytes() == 0, "desactivar la caché libera los archivos guardados")
        await sources.setCache(enabled: true)
    }

    @MainActor static func main() async throws {
        let fm = FileManager.default
        let media = SourceStorage(
            support: fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0],
            cache: fm.urls(for: .cachesDirectory, in: .userDomainMask)[0],
            temporary: fm.temporaryDirectory)
        let roots = [Store.root, Store.temp, media.imported, media.cache, media.session]
        guard roots.allSatisfy({ $0.path.hasPrefix(fm.currentDirectoryPath + "/") }) else {
            fatalError("La prueba requiere un directorio aislado")
        }
        var fails = 0
        var checks = 0
        func check(_ result: Bool, _ label: String) {
            checks += 1
            if !result { fails += 1 }
            print(result ? "OK" : "FAIL", label)
        }
        func disk() throws -> Library {
            Store.writer.sync {}
            return try JSONDecoder().decode(Library.self, from: Data(contentsOf: Store.journal))
        }
        let songs = Track.demos
        let r = Radio()
        r.settings.dj = false
        await preview(r, check: check)
        try await storage(r.sources, store: media, check: check)
        r.demo()
        check(await wait { r.playing && r.deck.next?.id == songs[1].id }, "primer tema y precarga del segundo")
        r.playNext(songs[2])
        check(
            await wait { r.deck.next?.id == songs[2].id && r.db.queue == ["d1", "d3", "d2"] },
            "reordenar invalida la precarga anterior")
        check(r.neighbor(-1) == nil && r.neighbor(1) == songs[2] && r.neighbor(2) == songs[1], "fundas de la cola reordenada")
        r.settings.loop = 1
        check(r.neighbor(-1) == songs[1], "repetir cola deja la última portada a la izquierda")
        r.settings.loop = 0
        check(await wait { r.deck.next?.id == songs[2].id }, "se recupera la precarga al salir de repetir cola")
        let before = r.history
        r.deck.scratching = true
        r.deck.onNeedle?(30,true)
        r.tick(31,200)
        check(r.meter.second == 30 && r.history == before, "la aguja manda sin inflar estadísticas")
        r.deck.scratching = false
        r.deck.onNeedle?(0,false)
        r.deck.blend = 0.04
        r.deck.transition()
        check(
            await wait { r.current?.id == "d3" && r.deck.next?.id == "d2" && r.system.shown?.id == "d3" },
            "mezcla avanza una posición y prepara el tema correcto")
        check(r.blend.previous == songs[0] && r.blend.fraction == 0.04, "se conserva el título saliente durante el cruce")
        r.deck.blend = 0.57
        check(r.blend.fraction == 0.57 && r.neighbor(-1) == songs[0], "el reloj de audio dirige la transición")
        r.seek(41.8)
        check(r.blend.fraction == 1 && r.blend.previous == nil, "buscar en la pista retira el cruce")
        check(Analysis.summarize([0,1,0.0625,.nan]) == Data([0,255,128,0]), "envolvente de energía sin valores inválidos")
        r.toggle()
        check(!r.playing && r.meter.second == 41.8 && r.deck.lastSeek == 41.8, "pausa conserva posición")
        let calls = r.deck.calls
        r.toggle()
        check(r.playing && r.deck.calls == calls, "reanuda sin volver a cargar la pista")
        r.favorite(songs[1])
        r.persist()
        let saved = try disk()
        check(
            saved.index == 1 && saved.queue == ["d1", "d3", "d2"] && saved.second == 41.8
                && saved.favorites.contains("d2"), "guardado real en disco de favoritos, cola, índice y tiempo")
        let loaded = Radio()
        check(
            loaded.current?.id == "d3" && loaded.meter.second == 41.8 && !loaded.playing,
            "restauración del proceso sin reproducción automática")
        loaded.toggle()
        check(
            await wait { loaded.playing && loaded.deck.lastSeek == 41.8 }, "restauración desde el segundo guardado"
        )
        loaded.jump(2)
        check(
            await wait { loaded.current?.id == "d2" && loaded.playing && loaded.meter.second == 0 },
            "salto manual reinicia posición")
        let afterJump = try disk()
        check(afterJump.index == 2 && afterJump.second == 0, "persistencia de la posición al saltar de tema")
        loaded.jump(0)
        loaded.jump(1)
        loaded.jump(2)
        check(
            await wait { loaded.current?.id == "d2" && loaded.deck.now?.id == "d2" && !loaded.loading },
            "saltos consecutivos conservan selección final")
        loaded.seek(59)
        let bad = Track(
            id: "l" + String(repeating: "0", count: 32), title: "Error", artist: "Test",
            file: "l" + String(repeating: "0", count: 32) + ".mp3")
        loaded.add([bad])
        loaded.play([bad])
        check(
            await wait { !loaded.loading && !loaded.playing && loaded.issue != nil },
            "error al abrir audio ausente libera el estado de carga")
        let errorSave = try disk()
        check(
            errorSave.queue == [bad.id] && errorSave.second == 0,
            "sin heredar el final de la canción anterior al fallar la siguiente")
        loaded.issue = nil
        loaded.play(songs)
        check(await wait { loaded.playing }, "selección válida después de error de archivo")
        loaded.stop()
        loaded.issue = nil
        loaded.deck.failNext = true
        loaded.play(songs)
        check(
            await wait { loaded.issue != nil && !loaded.playing && !loaded.loading },
            "error en el motor detiene carga y avisa")
        loaded.toggle()
        check(await wait { loaded.playing && loaded.deck.now != nil }, "reintentar tras fallo síncrono del motor")
        var library = Library()
        library.queue = ["d2", "d1"]
        library.second = 22
        library.favorites = ["d3"]
        var past = Listen(track:"d2",title:"Dos",artist:"Artista",genre:"Pop",seconds:29)
        loaded.mergeHistory([past,past])
        past.seconds = 8
        loaded.mergeHistory([past])
        try loaded.restore(library, keys: ["server": "fixture"])
        check(loaded.history.filter { $0.id == past.id }.map(\.seconds) == [29], "restaurar sin borrar ni duplicar escuchas")
        check(
            loaded.current?.id == "d2" && loaded.password == "fixture" && loaded.meter.second == 22
                && loaded.db.favorites.contains("d3"), "importar copia preserva canciones y repone ajustes")
        loaded.makeTrip(songs: songs, duration: 172, interventions: [], name: "Viaje")
        check(await wait { loaded.travel == nil && loaded.db.trips.count == 1 }, "guardar viaje accesible sin red")
        if let trip = loaded.db.trips.first {
            loaded.play(songs, trip: trip)
            check(await wait { loaded.playing && loaded.db.tripID == trip.id }, "reproducir viaje")
            loaded.removeTrip(trip)
            check(
                !loaded.playing && loaded.db.tripID == nil && loaded.db.queue.isEmpty,
                "borrar sesión activa detiene el reproductor")
        }
        let local = Track(id:"old", title:"Luz",artist:"Prueba",duration:200)
        let same = Track(id:"new", title:"Luz",artist:"Prueba",duration:200)
        var pending = Library()
        pending.pending = [local]
        pending.favorites = ["old"]
        pending.queue = ["old","d1","d1"]
        pending.shelves = [Shelf(name:"Original",ids:["old","d1"])]
        pending.index = 2
        pending.second = 18.5
        pending.settings.writer = "openai"
        pending.cloudAllowed = true
        try loaded.restore(pending,keys:["openai":"test"])
        check(loaded.db.queue == ["d1","d1"] && loaded.db.index == 1, "cola reproducible con archivo pendiente y tema repetido")
        check(loaded.activeHost.writer == "local", "una copia no puede autorizar uso externo")
        check(loaded.db.exportSnapshot.queue == pending.queue && loaded.db.exportSnapshot.index == 2, "reexportación con referencias pendientes")
        loaded.add([Track(id:"conflict",title:"Luz",artist:"Prueba",duration:355)])
        check(loaded.db.pending.count == 1, "no confundir una versión más larga")
        loaded.add([same])
        check(loaded.db.queue == ["new","d1","d1"] && loaded.db.index == 2 && loaded.meter.second == 18.5, "recuperar orden y posición de la cola completa")
        check(loaded.db.shelves.first?.ids == ["new","d1"] && loaded.db.favorites == ["new"], "reasociar favoritos y listas sin repetirlos")
        Store.writer.sync {}
        check(loaded.neighbor(-1)?.id == "d1" && loaded.neighbor(1) == nil, "dos apariciones del mismo tema conservan sus posiciones")
        let expected = 36 + 5 + 8 // Reproducción y copias, vista previa, almacenamiento.
        print("Pruebas", checks, "de", expected, "· Fallos", fails)
        if fails > 0 || checks != expected { exit(1) }
    }
}
