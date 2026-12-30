import Foundation
import Combine
#if canImport(AVFoundation)
import AVFoundation
#endif

@MainActor final class ClockReadout: ObservableObject {
    @Published var second = 0.0
    @Published var duration = 0.0
}

// Solo la carátula y los créditos se actualizan con cada paso de la mezcla.
@MainActor final class BlendReadout: ObservableObject {
    private(set) var previous: Track?
    private(set) var artwork: URL?
    private(set) var artPending = false
    @Published private(set) var fraction: Double = 1
    func begin(_ track: Track?, artwork: URL?, progress: Double?, pending: Bool = false) {
        artPending = pending
        previous = track
        self.artwork = artwork
        update(progress)
    }
    func update(_ progress: Double?) {
        guard let progress, progress.isFinite, previous != nil else {
            previous = nil
            artwork = nil
            fraction = 1
            return
        }
        fraction = min(1,max(0,progress))
    }
}

@MainActor final class Radio: ObservableObject {
    static let shared = Radio()
    @Published var db = Library()
    @Published var station: WebStation?
    @Published var tagging: Track?
    private var listening = ListeningClock()
    #if canImport(AVFoundation)
    private var stream: AVPlayer?
    private var streamStatus: NSKeyValueObservation?
    private var streamState: NSKeyValueObservation?
    private var streamEnd: NSObjectProtocol?
    private var streamFailed: NSObjectProtocol?
    private var streamTimeout: Task<Void,Never>?
    private var streamTimer: Any?
    #endif
    var displayed: Track? { station?.item ?? current }
    var history: [Listen] {
        var rows = db.listens ?? []
        if let run = listening.run {
            if let i = rows.lastIndex(where:{ $0.id == run.id }) {
                rows[i].seconds = max(rows[i].seconds,run.seconds)
            }
            else { rows.append(run) }
        }
        return rows
    }
    var canSyncHistory: Bool { allowedToSave }
    func mergeHistory(_ rows: [Listen]) {
        guard allowedToSave else { return }
        // La descarga puede coincidir con una escucha activa o un cambio de pista.
        let local = history
        let merged = HistoryExchange.merge(local,rows,tracks:db.tracks)
        guard merged != local else { return }
        db.listens = merged
        persist()
    }
    private func finishRun() {
        if listening.run != nil { db.listens = history }
        listening.reset()
    }
    func setTags(_ names: String, on song: Track) {
        var tags = db.tags ?? [:]
        let values = Array(CustomTags.parse(names).prefix(16)).map { String($0.prefix(40)) }
        tags[song.id] = values.isEmpty ? nil : values
        db.tags = tags
        persist()
    }
    func favoriteStation(_ value: WebStation) {
        var items = db.stations ?? []
        if let i = items.firstIndex(where:{ $0.id == value.id }) { items[i].favorite.toggle() }
        else { var v = value; v.favorite = true; items.insert(v,at:0) }
        db.stations = items
        persist()
    }
    func stopStation() {
        guard station != nil else { return }
        #if canImport(AVFoundation)
        streamTimeout?.cancel()
        streamStatus = nil
        streamState = nil
        for observer in [streamEnd,streamFailed].compactMap({ $0 }) {
            NotificationCenter.default.removeObserver(observer)
        }
        streamEnd = nil
        streamFailed = nil
        if let token = streamTimer { stream?.removeTimeObserver(token); streamTimer = nil }
        stream?.pause()
        stream = nil
        try? AVAudioSession.sharedInstance().setActive(false,options:.notifyOthersOnDeactivation)
        #endif
        station = nil
        loading = false
        playing = false
        broadcast()
    }
    #if canImport(AVFoundation)
    func tune(_ station: WebStation) {
        guard let url = station.url else { issue = Notice("Introduce una emisión HTTPS directa."); return }
        stop()
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback,mode:.default,policy:.longFormAudio,options:[])
            try session.setActive(true)
        } catch { report(error); return }
        var previous = db.stations ?? []
        var saved = station
        saved.favorite = previous.first { $0.id == station.id }?.favorite ?? station.favorite
        previous.removeAll { $0.id == station.id }
        previous.insert(saved,at:0)
        db.stations = previous
        self.station = saved
        loading = true
        let item = AVPlayerItem(url:url)
        let player = AVPlayer(playerItem:item)
        stream = player
        streamStatus = item.observe(\.status,options:[.initial,.new]) { [weak self,weak player] item,_ in
            guard item.status == .failed else { return }
            Task { @MainActor in
                guard let self, let player, self.stream === player else { return }
                self.stopStation()
                self.issue = Notice("No se pudo abrir la emisión. Comprueba el enlace directo y la conexión.")
            }
        }
        streamState = player.observe(\.timeControlStatus,options:[.new]) { [weak self] player,_ in
            Task { @MainActor in
                guard let self, self.stream === player else { return }
                self.playing = player.timeControlStatus == .playing
                self.loading = player.timeControlStatus == .waitingToPlayAtSpecifiedRate
                if self.playing { self.streamTimeout?.cancel() }
                self.broadcast()
            }
        }
        streamTimer = player.addPeriodicTimeObserver(forInterval:CMTime(seconds:2,preferredTimescale:1),queue:.main) { [weak self,weak player] _ in
            Task { @MainActor in
                guard let self, let player,self.stream === player,let end = self.sleepUntil, Date() >= end else { return }
                self.sleepUntil = nil
                self.stopStation()
            }
        }
        let ended: @Sendable (Notification) -> Void = { [weak self,weak player] _ in
            Task { @MainActor in
                guard let self,let player,self.stream === player else { return }
                self.stopStation()
                self.issue = Notice("La emisora ha interrumpido la señal.")
            }
        }
        streamEnd = NotificationCenter.default.addObserver(forName:AVPlayerItem.didPlayToEndTimeNotification,object:item,queue:.main,using:ended)
        streamFailed = NotificationCenter.default.addObserver(forName:AVPlayerItem.failedToPlayToEndTimeNotification,object:item,queue:.main,using:ended)
        streamTimeout = Task { [weak self,weak player] in
            try? await Task.sleep(nanoseconds:30_000_000_000)
            guard !Task.isCancelled,let self,let player,self.stream === player, self.loading else { return }
            self.stopStation()
            self.issue = Notice("La emisora tarda en responder. Prueba otra señal.")
        }
        player.play()
        persist()
        broadcast()
    }
    #endif
    @Published var playing = false
    @Published var loading = false
    @Published var connecting = false
    @Published var importing = false
    @Published var voice: String?
    @Published private(set) var resolvedCover: ResolvedCover?
    var artwork: URL? { resolvedCover?.track == current?.id ? resolvedCover?.url : nil }
    @Published var lines: [Line] = []
    @Published var issue: Notice?
    @Published var djIssue: String?
    @Published var travelProgress: String?
    @Published var sleepUntil: Date?
    @Published var keys: Keys = [:]
    let meter = ClockReadout()
    let blend = BlendReadout()
    let sources = Sources()
    let host = Host()
    let deck = AudioDeck()
    let system = SystemPlayer()
    private var allowedToSave = true
    private var memory: [String:Track] = [:]
    private var start: Task<Void,Never>?
    private var prepare: Task<Void,Never>?
    private var details: Task<Void,Never>?
    private var delayedSave: Task<Void,Never>?
    private var delayedCue: Task<Void,Never>?
    @Published private(set) var testingVoice = false
    private var test: Task<Void,Never>?
    private var hasDeck = false
    private var marks = Set<Int>()
    private var lastSave = -1
    private var lastBroadcast = -1
    private var lastNeedleUpdate: TimeInterval?
    private var reserved: Int?
    private var scanning = Set<String>()
    var travel: Task<Void,Never>?
    var current: Track? { db.queue.indices.contains(db.index) ? memory[db.queue[db.index]] : nil }
    var trip: Trip? { db.trips.first { $0.id == db.tripID } }
    var password: String { keys["server"] ?? "" }
    var activeHost: Settings {
        var config = settings
        if db.cloudAllowed != true { config.writer = "local"; config.voice = "apple" }
        return config
    }
    var settings: Settings {
        get { db.settings }
        set {
            let previous = db.settings
            db.settings = newValue
            deck.configure(newValue)
            if previous.keepCache != newValue.keepCache { Task { await sources.setCache(enabled:settings.keepCache) } }
            if previous.onlineLyrics != newValue.onlineLyrics { refreshDetails() }
            if previous.interval != newValue.interval { schedule() }
            if previous.loop != newValue.loop || previous.dj != newValue.dj || previous.preload != newValue.preload || previous.interval != newValue.interval {
                stageNext()
            } else if previous.soul != newValue.soul || previous.writer != newValue.writer || previous.voice != newValue.voice ||
                        previous.scriptVariety != newValue.scriptVariety || previous.chatModel != newValue.chatModel || previous.geminiVoice != newValue.geminiVoice ||
                        previous.grokVoice != newValue.grokVoice || previous.appleID != newValue.appleID || previous.elevenID != newValue.elevenID ||
                        previous.expression != newValue.expression || previous.dialect != newValue.dialect ||
                        previous.elevenModel != newValue.elevenModel || previous.elevenDelivery != newValue.elevenDelivery || previous.openVoice != newValue.openVoice || previous.persona != newValue.persona || previous.length != newValue.length ||
                        previous.magID != newValue.magID || previous.rate != newValue.rate || previous.studioID != newValue.studioID ||
                        previous.model != newValue.model || previous.endpoint != newValue.endpoint || previous.studioURL != newValue.studioURL {
                updateCue()
            }
            saveSoon()
        }
    }

    init() {
        do { db = try Store.load() }
        catch { allowedToSave = false; issue = Notice("No se pudo leer la biblioteca. Se conservará intacta. Prueba a abrir la app de nuevo.") }
        #if targetEnvironment(simulator) && DEBUG
        let isGallery = ProcessInfo.processInfo.arguments.contains("-OndiaSkinGallery")
        #else
        let isGallery = false
        #endif
        if !isGallery {
            do { keys = try Vault.read() } catch { report(error) }
        }
        rebuild()
        meter.second = db.second
        meter.duration = current?.duration ?? 0
        deck.configure(settings)
        deck.onProgress = { [weak self] time,length in self?.tick(time,length) }
        deck.onNeedle = { [weak self] seconds, active in
            guard let self, self.station == nil, seconds.isFinite else { return }
            self.meter.second = max(0,seconds)
            self.listening.anchor(self.meter.second)
            if let end = self.sleepUntil, Date() >= end {
                self.sleepUntil = nil
                self.deck.pause()
            }
            let now = ProcessInfo.processInfo.systemUptime
            if !active || self.lastNeedleUpdate.map({ now - $0 >= 0.5 }) != false {
                self.lastNeedleUpdate = active && self.deck.scratching ? now : nil
                self.broadcast()
            }
            if !active { self.saveSoon() }
        }
        deck.onBlend = { [weak self] progress in self?.blend.update(progress) }
        deck.onPlaying = { [weak self] flag in
            guard let self else { return }
            guard self.station == nil else { return }
            self.listening.anchor(self.meter.second)
            self.playing = flag
            self.broadcast()
            if !flag { self.persist() }
        }
        deck.onError = { [weak self] message in guard let self else { return }; self.loading = false; self.hasDeck = self.deck.hasItem; self.issue = Notice(message) }
        deck.onVoice = { [weak self] words in self?.voice = words }
        deck.onTransition = { [weak self] id in self?.moved(id) }
        deck.onEnded = { [weak self] in self?.next(automatic:true) }
        system.install(self)
        Task { await sources.setCache(enabled:settings.keepCache) }
        refreshDetails()
    }

    func rebuild() {
        memory = Dictionary(db.tracks.map { ($0.id,$0) },uniquingKeysWith:{ _,b in b })
        db.queue.removeAll { memory[$0] == nil }
        if !db.queue.indices.contains(db.index) { db.index = 0; db.second = 0 }
        schedule()
    }

    func tracks(_ ids: [String]) -> [Track] { ids.compactMap { memory[$0] } }
    func neighborIndex(_ offset: Int) -> Int? {
        let n = db.queue.count
        guard n > 1, abs(offset) < n, db.queue.indices.contains(db.index) else { return nil }
        let i = db.index + offset
        if db.queue.indices.contains(i) { return i }
        return settings.loop == 1 ? (i + n) % n : nil
    }
    func neighbor(_ offset: Int) -> Track? {
        guard let i = neighborIndex(offset) else { return nil }
        return memory[db.queue[i]]
    }
    func schedule() {
        marks = trip.map { Set($0.cues.keys) } ?? Program.cues(tracks(db.queue),interval:settings.interval)
    }
    func updateCue() {
        delayedCue?.cancel()
        delayedCue = Task {
            try? await Task.sleep(nanoseconds:1_300_000_000)
            if !Task.isCancelled { stageNext() }
        }
    }

    func report(_ e: Error) {
        if !(e is CancellationError) && !Task.isCancelled { issue = Notice(e.localizedDescription) }
    }
    func persist() {
        guard allowedToSave else { return }
        delayedSave?.cancel()
        var snap = db
        snap.second = meter.second
        if listening.run != nil { snap.listens = history }
        Store.save(snap) { [weak self] in self?.issue = Notice("No se pudieron guardar los cambios. Revisa el espacio disponible.") }
    }
    func saveSoon() {
        delayedSave?.cancel()
        delayedSave = Task {
            try? await Task.sleep(nanoseconds:600_000_000)
            if !Task.isCancelled { persist() }
        }
    }
    func storeKeys(_ value: Keys) throws {
        try Vault.write(value)
        keys = value
        Task { await host.resetScripts() }
        djIssue = nil
        updateCue()
    }

    func tick(_ second: Double,_ length: Double) {
        guard !deck.scratching, second.isFinite, length.isFinite, second < 1e9 else { return }
        if playing, station == nil, let song = current { listening.sample(song,position:second) }
        meter.second = max(0,second)
        meter.duration = length > 0 ? length : current?.duration ?? 0
        if let end = sleepUntil, Date() >= end { sleepUntil = nil; deck.pause() }
        if Int(second)/5 != lastBroadcast { broadcast(); lastBroadcast = Int(second)/5 }
        if Int(second)/20 != lastSave { saveSoon(); lastSave = Int(second)/20 }
    }
    func broadcast() {
        if let station {
            system.update(station.item,artwork:nil,position:0,duration:0,rate:playing ? 1 : 0)
            return
        }
        system.update(current,artwork:artwork,position:meter.second,duration:meter.duration,rate:playing && !deck.scratching ? settings.speed : 0)
    }
    func toggle() {
        #if canImport(AVFoundation)
        if let station {
            if playing || loading { stream?.pause(); loading = false; playing = false; broadcast() }
            else { tune(station) }
            return
        }
        #endif
        db.waiting = nil
        if playing { deck.pause() }
        else if loading { stop() }
        else if hasDeck { deck.resume() }
        else if current != nil { launch(at:meter.second) }
        else if !db.tracks.isEmpty { play(db.tracks) }
    }
    func stop() {
        stopStation()
        finishRun()
        start?.cancel(); prepare?.cancel(); details?.cancel()
        test?.cancel()
        test = nil
        testingVoice = false
        lastNeedleUpdate = nil
        deck.stop()
        reserved = nil
        loading = false
        hasDeck = false
    }
    func seek(_ second: Double) {
        guard station == nil else { return }
        meter.second = max(0,min(second,meter.duration))
        listening.anchor(meter.second)
        if hasDeck { deck.seek(meter.second) }
        broadcast()
    }
    func previous() {
        guard station == nil else { return }
        if meter.second > 4 || db.index == 0 { seek(0) } else { jump(db.index-1) }
    }
    private func successor(automatic: Bool) -> Int? {
        guard !db.queue.isEmpty else { return nil }
        if automatic && settings.loop == 2 { return db.index }
        return db.index+1 < db.queue.count ? db.index+1 : settings.loop == 1 ? 0 : nil
    }
    func next(automatic: Bool = false) {
        guard station == nil else { return }
        if let index = successor(automatic:automatic) { jump(index) }
        else if automatic { stop(); meter.second = 0; persist(); broadcast() }
    }
    func jump(_ index: Int) {
        guard db.queue.indices.contains(index) else { return }
        db.index = index
        launch()
    }
    func play(_ songs: [Track], from selected: Track? = nil, trip: Trip? = nil, shuffle: Bool? = nil) {
        guard !songs.isEmpty else { return }
        let reorder = trip == nil && (shuffle ?? settings.shuffle)
        let base = reorder ? (settings.grouping ? Program.session(songs,measures:db.measures) : songs.shuffled()) : songs
        let arranged = reorder && selected != nil ? [selected!] + base.filter { $0.id != selected?.id } : base
        db.tripID = trip?.id
        db.queue = arranged.map(\.id)
        db.index = selected.flatMap { db.queue.firstIndex(of:$0.id) } ?? 0
        schedule()
        launch()
    }
    func requeue(_ future: [String]) {
        guard trip == nil, current != nil else { return }
        db.waiting = nil
        db.queue = Array(db.queue.prefix(db.index+1)) + future
        schedule()
        stageNext()
        persist()
    }
    func shuffleQueue() {
        guard trip == nil else { return }
        db.settings.shuffle.toggle()
        let future = tracks(Array(db.queue.dropFirst(db.index+1)))
        let ids = Set(future.map(\.id))
        let new = settings.shuffle ? (settings.grouping ? Program.session(future,measures:db.measures) : future.shuffled()) : db.tracks.filter { ids.contains($0.id) }
        requeue(new.map(\.id))
        persist()
    }
    func playNext(_ t: Track) {
        if current == nil { play([t]); return }
        requeue([t.id] + db.queue.dropFirst(db.index+1).filter { $0 != t.id })
    }
    func favorite(_ t: Track) {
        if !db.favorites.insert(t.id).inserted { db.favorites.remove(t.id) }
        persist()
    }

    func add(_ songs: [Track]) {
        let linking = db.waiting != nil
        db.add(songs)
        rebuild()
        if linking {
            meter.second = db.second
            meter.duration = current?.duration ?? 0
            refreshDetails()
        }
        persist()
    }
    func demo() { add(Track.demos); play(Track.demos,shuffle:false) }
    func loadFiles(_ urls: [URL]) {
        guard !importing else { return }
        importing = true
        Task {
            defer { importing = false }
            do { add(try await sources.importFiles(urls)) } catch { report(error) }
        }
    }
    func connect(_ server: Server, password: String) {
        guard !connecting, travel == nil else { return }
        connecting = true
        Task {
            defer { connecting = false }
            do {
                let songs = try await sources.catalog(server,password:password)
                guard !songs.isEmpty else { throw Notice("El servidor no ha devuelto canciones.") }
                var new = keys
                new["server"] = password
                if server.kind == "ondia" { new["portableRemote"] = nil }
                try storeKeys(new)
                let holding = Set(db.trips.flatMap(\.ids))
                let ids = Set(songs.map(\.id))
                let kept: Set<String> = new["portableRemote"] == nil ? ["local","demo"] : ["local","demo","ondia"]
                if let t = current, !kept.contains(t.source), !ids.contains(t.id), trip == nil { stop(); db.queue = [] }
                db.tracks.removeAll { !kept.contains($0.source) && !holding.contains($0.id) && !ids.contains($0.id) }
                db.server = server
                add(songs)
                if hasDeck { stageNext() }
            } catch { report(error) }
        }
    }

    private func access(_ t: Track) -> (Server,String) {
        if t.source == "ondia", db.server.kind != "ondia", let other = RemoteAccess.secondary(keys) {
            return (Server(url:other.url,kind:"ondia"),other.token)
        }
        return (db.server,password)
    }

    func cover(_ t: Track, online: Bool) async -> URL? {
        if t.source == "demo" { return Bundle.main.url(forResource:"demo"+t.file,withExtension:"jpg") }
        let (server,key) = access(t)
        return await sources.cover(t,server:server,password:key,online:online)
    }

    private func lyrics(_ t: Track, online: Bool) async -> [Line] {
        guard t.source != "demo" else { return [] }
        let (server,key) = access(t)
        let text = await sources.lyrics(t,online:online && settings.onlineLyrics,server:server,password:key)
        return Line.parse(text ?? "")
    }

    func refreshDetails() {
        details?.cancel()
        lines = []
        guard let t = current else { resolvedCover = nil; return }
        let online = trip == nil
        details = Task {
            async let lyric = lyrics(t,online:online)
            let art = await cover(t,online:online)
            guard !Task.isCancelled, current?.id == t.id else { return }
            resolvedCover = ResolvedCover(track:t.id,url:art)
            broadcast()
            let rows = await lyric
            if !Task.isCancelled { lines = rows }
        }
    }

    private func file(_ t: Track, pin: Bool = false, online: Bool = true, stream: Bool = false) async throws -> URL {
        if t.source == "demo", let url = Bundle.main.url(forResource:t.file,withExtension:"mp3") { return url }
        let (server,key) = access(t)
        if stream && online { return try await sources.stream(t,server:server,password:key) }
        return try await sources.audio(t,server:server,password:key,offline:pin,online:online)
    }
    func wrappedAudio(_ t: Track) async -> URL? {
        try? await file(t,online:false)
    }
    private func measure(_ t: Track, _ url: URL) async throws -> Analysis {
        if let m = db.measures[t.id], m.duration > 0 {
            // Las bibliotecas anteriores no tienen forma de onda. No retrasar el inicio.
            if m.envelope == nil && url.isFileURL && scanning.count < 2 && scanning.insert(t.id).inserted {
                Task(priority:.background) { [weak self] in
                    let data = await AudioDeck.analyze(url)
                    guard let self else { return }
                    self.scanning.remove(t.id)
                    if let envelope = data.envelope, self.db.measures[t.id] == m {
                        self.db.measures[t.id]?.envelope = envelope
                        self.saveSoon()
                    }
                }
            }
            return m
        }
        let result = await AudioDeck.analyze(url)
        try Task.checkCancellation()
        if result.duration > 0 { db.measures[t.id] = result; saveSoon() }
        return result
    }
    private func audio(_ t: Track,_ url: URL,_ a: Analysis,_ lines: [Line],_ v: VoiceItem?) -> AudioItem {
        let start = [a.firstVocal,lines.first?.time].compactMap { $0 }.min()
        let end = [a.lastVocal,lines.last?.time].compactMap { $0 }.max()
        return AudioItem(id:t.id,url:url,analysis:a,firstVocal:t.source == "demo" ? t.duration : start,
                         lastVocal:t.source == "demo" ? 0 : end,voice:v)
    }
    private func cue(_ i: Int, songs: [Track], config: Settings, keys: Keys, destination: URL) async throws -> VoiceItem {
        let text = try await host.script(songs[i],previous:i == 0 ? nil : songs[i-1],
                        following:Array(songs.dropFirst(i+1).prefix(3)),settings:config,keys:keys)
        try Task.checkCancellation()
        return try await host.speech(text,settings:config,keys:keys,destination:destination)
    }
    private func intervention(_ i: Int) async -> VoiceItem? {
        guard settings.dj, marks.contains(i), !Task.isCancelled else { return nil }
        if let trip {
            guard let name = trip.cues[i] else { return nil }
            let url = Store.trips.appendingPathComponent(trip.id).appendingPathComponent(name)
            return VoiceItem(text:"DJ · " + trip.name,file:url,voiceID:"",rate:1)
        }
        let songs = tracks(db.queue)
        guard songs.indices.contains(i) else { return nil }
        do {
            let item = try await cue(i,songs:songs,config:activeHost,keys:keys,destination:Store.temp.appendingPathComponent(UUID().uuidString))
            try Task.checkCancellation()
            djIssue = nil
            return item
        } catch {
            if Task.isCancelled { return nil }
            djIssue = "Se usó la voz de Apple. " + error.localizedDescription
            return VoiceItem(text:"\(songs[i].title), de \(songs[i].artist).",file:nil,voiceID:settings.appleID,rate:settings.rate,persona:settings.persona)
        }
    }

    func launch(at seconds: Double = 0) {
        guard let song = current else { return }
        db.waiting = nil
        meter.second = seconds
        meter.duration = song.duration
        stop()
        loading = true
        listening.anchor(seconds)
        refreshDetails()
        let online = trip == nil
        let index = db.index
        start = Task {
            do {
                async let speech = seconds == 0 ? intervention(index) : nil
                let url = try await file(song,online:online,stream:true)
                let measure = url.isFileURL ? try await self.measure(song,url) : db.measures[song.id] ?? Analysis(duration:song.duration)
                let item = await audio(song,url,measure,lines,speech)
                try Task.checkCancellation()
                loading = false
                hasDeck = true
                deck.play(item,at:seconds)
                stageNext()
                if !url.isFileURL {
                    let local = try await file(song)
                    let a = try await self.measure(song,local)
                    try Task.checkCancellation()
                    deck.replaceStream(audio(song,local,a,lines,nil))
                }
            } catch {
                if !Task.isCancelled {
                    loading = false
                    if !playing { report(error) }
                }
            }
        }
    }

    func stageNext() {
        guard station == nil else { return }
        prepare?.cancel()
        deck.stage(nil)
        reserved = nil
        guard hasDeck, let i = successor(automatic:true), let t = memory[db.queue[i]] else { return }
        let online = trip == nil
        prepare = Task {
            do {
                async let live = intervention(i)
                async let rows = lyrics(t,online:online)
                let url = try await file(t,online:online)
                let a = try await measure(t,url)
                let item = await audio(t,url,a,rows,live)
                try Task.checkCancellation()
                reserved = i
                deck.stage(item)
                if online && settings.preload > 1 {
                    for other in tracks(Array(db.queue.dropFirst(i+1).prefix(settings.preload-1))) {
                        try Task.checkCancellation()
                        _ = try? await file(other)
                    }
                }
            } catch {
                if !Task.isCancelled { djIssue = "No se pudo preparar \(t.title). Se reintentará al cambiar de tema." }
            }
        }
    }

    private func moved(_ id: String) {
        guard let i = reserved, db.queue.indices.contains(i), db.queue[i] == id else { return }
        start?.cancel()
        finishRun()
        listening.anchor(0)
        blend.begin(current,artwork:artwork,progress:deck.blend,pending:resolvedCover?.track != current?.id)
        db.index = i
        meter.second = 0
        meter.duration = current?.duration ?? 0
        refreshDetails()
        persist()
        broadcast()
        Task { [weak self] in
            if self?.reserved == i { self?.stageNext() }
        }
    }
    func cancelVoiceTest() {
        test?.cancel()
        test = nil
        testingVoice = false
        deck.silence()
    }

    func tryVoice() {
        cancelVoiceTest()
        testingVoice = true
        test = Task {
            defer {
                if !Task.isCancelled {
                    testingVoice = false
                    test = nil
                }
            }
            do {
                try Task.checkCancellation()
                let item = try await host.speech("Llevo desde las once con esta canción en la cabeza. A ver cuánto te dura a ti.",
                      settings:activeHost,keys:keys,destination:Store.temp.appendingPathComponent(UUID().uuidString))
                try Task.checkCancellation()
                deck.speak(item)
            } catch { report(error) }
        }
    }

    func travelPlan(hours: Int, interval: Int, dj: Bool, list: [Track]) throws -> ([Track],Double,Set<Int>) {
        let plan = try Program.travel(list,hours:hours,settings:settings,measures:db.measures)
        return (plan.0,plan.1,dj ? Program.cues(plan.0,interval:interval) : [])
    }

    func makeTrip(songs: [Track], duration: Double, interventions: Set<Int>, name: String) {
        guard travel == nil, !connecting else { return }
        let config = activeHost, credentials = keys
        let id = UUID().uuidString
        let folder = Store.trips.appendingPathComponent(id)
        travelProgress = "Preparando \(songs.count) temas"
        travel = Task {
            defer { travelProgress = nil; travel = nil }
            do {
                try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true)
                var voices: [Int:String] = [:]
                for (i,t) in songs.enumerated() {
                    try Task.checkCancellation()
                    travelProgress = "\(i+1) de \(songs.count) · \(t.title)"
                    let u = try await file(t,pin:true)
                    let m = try await measure(t,u)
                    guard m.duration > 0 else { throw Notice("No se pudo analizar \(t.title).") }
                    _ = await lyrics(t,online:true)
                    _ = await cover(t,online:true)
                }
                for (n,i) in interventions.sorted().enumerated() {
                    try Task.checkCancellation()
                    travelProgress = "DJ · \(n+1) de \(interventions.count)"
                    let base = folder.appendingPathComponent(String(i))
                    let item = try await cue(i,songs:songs,config:config,keys:credentials,destination:base)
                    if let file = item.file { voices[i] = file.lastPathComponent }
                    else {
                        let dest = base.appendingPathExtension("caf")
                        try await AudioDeck.renderVoice(item,to:dest)
                        voices[i] = dest.lastPathComponent
                    }
                }
                try Task.checkCancellation()
                db.trips.append(Trip(id:id,name:name,ids:songs.map(\.id),cues:voices,duration:duration))
                persist()
            } catch {
                try? FileManager.default.removeItem(at:folder)
                await sources.removeOffline(except:Set(db.trips.flatMap(\.ids)))
                report(error)
            }
        }
    }
    func removeTrip(_ item: Trip) {
        guard travel == nil else { return }
        if db.tripID == item.id { stop(); db.tripID = nil; db.queue = []; meter.second = 0; refreshDetails(); broadcast() }
        db.trips.removeAll { $0.id == item.id }
        try? FileManager.default.removeItem(at:Store.trips.appendingPathComponent(item.id))
        persist()
        let keep = Set(db.trips.flatMap(\.ids))
        Task { await sources.removeOffline(except:keep) }
    }
    func restore(_ library: Library, keys replacement: Keys) throws {
        guard !connecting, !importing, travel == nil else { throw Notice("Espera a que termine la importación o el viaje.") }
        var new = library
        var restored = replacement
        for service in ["openai","eleven","magnific","gemini","grok"] where restored[service] == nil {
            restored[service] = keys[service]
        }
        if new.server.url.isEmpty && replacement["server"] == nil {
            new.server = db.server
            restored["server"] = keys["server"]
            restored["portableRemote"] = keys["portableRemote"]
        }
        let demos = Set(new.pending.filter { $0.source == "demo" }.map(\.id))
        new.add(Track.demos.filter { demos.contains($0.id) })
        new.add(db.tracks.filter { ["local","demo"].contains($0.source) })
        if new.server == db.server && restored["server"] == password {
            new.add(db.tracks.filter { $0.source == (new.server.kind == "ondia" ? "ondia" : "subsonic") })
        }
        var endpoints: [String:SourceEndpoint] = [:]
        if let secret = replacement["server"], !new.server.url.isEmpty {
            endpoints[new.server.kind == "ondia" ? "ondia" : "subsonic"] = try? SourcePlatform.endpoint(new.server,password:secret)
        }
        if let extra = RemoteAccess.secondary(replacement), new.server.kind != "ondia" {
            endpoints["ondia"] = try? SourcePlatform.endpoint(Server(url:extra.url,kind:"ondia"),password:extra.token)
        }
        let remote: [Track] = new.pending.compactMap { ref in
            guard let endpoint = endpoints[ref.source], SourceEndpoint.validID(ref.remoteID,ondia:endpoint.isOndia) else { return nil }
            var t = ref
            t.id = endpoint.trackID(ref.remoteID)
            return t
        }
        new.add(remote)
        new.trips = db.trips
        let pinned = Set(new.trips.flatMap(\.ids))
        let known = Set(new.tracks.map(\.id))
        new.tracks += db.tracks.filter { pinned.contains($0.id) && !known.contains($0.id) }
        new.measures = db.measures.filter { known.contains($0.key) || pinned.contains($0.key) }
        new.cloudAllowed = false
        new.settings.onlineLyrics = false
        new.reconcileQueue()
        new.listens = HistoryExchange.merge(history,new.listens ?? [],tracks:new.tracks)
        stop()
        delayedSave?.cancel()
        try Store.replace(new,keys:restored)
        keys = restored
        Task { await host.resetScripts() }
        db = new
        rebuild()
        meter.second = db.second
        meter.duration = current?.duration ?? 0
        deck.configure(settings)
        allowedToSave = true
        persist()
        Task { await sources.setCache(enabled:settings.keepCache) }
        refreshDetails()
        broadcast()
    }
}
