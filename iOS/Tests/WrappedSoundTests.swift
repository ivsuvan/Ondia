// SPDX-License-Identifier: GPL-3.0-only
// swiftc -swift-version 5 Core/{Models,WrappedSound}.swift Tests/WrappedSoundTests.swift -o /tmp/wrapped && /tmp/wrapped
import Foundation

@MainActor private final class TestOutput: WrappedOutput {
    var queue: WrappedQueue? = WrappedQueue(ids:["a","b"],index:0,current:"a",second:23,sleepUntil:nil)
    var busy = false
    var playing = true
    var paused = 0
    var resumed = 0
    var delayed = false
    var unavailable = Set<String>()
    var attempts = [String]()
    var clips = [(id:String,page:Int,elapsed:TimeInterval)]()
    var current: String?
    var fades = 0
    var now: TimeInterval = 30

    func pauseQueue() -> WrappedQueue? {
        guard playing, !busy else { return nil }
        playing = false
        paused += 1
        return queue
    }
    func resumeQueue() { resumed += 1; playing = true }
    func play(id: String, page: Int, elapsed: TimeInterval) async -> String? {
        attempts.append(id)
        if delayed { try? await Task.sleep(nanoseconds:500_000_000) }
        guard !Task.isCancelled, !unavailable.contains(id) else { return nil }
        precondition(current == nil)
        current = id
        clips.append((id,page,elapsed))
        return id
    }
    func fadeOut() { fades += 1 }
    func stop(keepSession: Bool) { current = nil }
}

@main @MainActor struct WrappedSoundTests {
    private static func wait(_ ready: () -> Bool, line: Int = #line) async {
        for _ in 0..<1000 {
            if ready() { return }
            try? await Task.sleep(nanoseconds:2_000_000)
        }
        fatalError("Tiempo de espera agotado en la línea \(line)")
    }

    static func main() async {
        func listens(_ id: String, _ artist: String, _ genre: String, _ count: Int) -> [Listen] {
            (0..<count).map { _ in Listen(track:id,title:id,artist:artist,genre:genre,seconds:10) }
        }
        let history = listens("a","A","Rock",7) + listens("b","B","Rock",6) +
            listens("c","B","Pop",5) + listens("d","D","Soul",4) + listens("e","E","Jazz",3)
        let summary = ListeningSummary(history)
        let ids = Set(history.map(\.track))
        let choices = WrappedClips.choices(summary,available:ids)
        precondition(choices.count == 5 && choices[1] == ["a"])
        precondition(Set(choices[2]) == ["b","c"] && Set(choices[3]) == ["a","b"])
        precondition(Set(choices.compactMap(\.first)).count == 5)
        precondition(choices[2].first == "c" && choices[3].first == "b")
        let missing = WrappedClips.choices(summary,available:["d","e","d1"])
        precondition(missing[1].isEmpty && missing[2].isEmpty && missing[3].isEmpty)
        precondition(!missing.joined().contains("d1"))
        let solo = ListeningSummary(listens("a","A","Rock",1))
        precondition(WrappedClips.choices(solo,available:ids).allSatisfy { $0 == ["a"] })
        let offsets = (0..<5).map { WrappedClips.start(length:180,page:$0,elapsed:0) }
        precondition(Set(offsets).count == 5 && offsets.sorted() == offsets)
        precondition(WrappedClips.start(length:3,page:2,elapsed:5) == 2)
        precondition(WrappedClips.start(length:.nan,page:2,elapsed:5) == 0)
        precondition(WrappedClips.start(length:8.1,page:4,elapsed:1) == 1)
        precondition(WrappedClips.start(length:5000,page:4,elapsed:4) < 240)

        let out = TestOutput()
        let sound = WrappedSound { out.now }
        sound.open(summary:summary,ids:ids,output:out)
        await wait { out.current != nil }
        precondition(out.paused == 1 && !out.playing)
        out.now += 3
        sound.pause()
        precondition(out.current == nil && sound.elapsed == 3)
        out.now += 50
        sound.togglePause()
        await wait { out.clips.count == 2 }
        precondition(out.clips.last?.elapsed == 3 && out.clips[0].id == out.clips[1].id)
        sound.toggleMute()
        precondition(out.current == nil && sound.muted)
        await Task.yield()
        out.now += 1
        await wait { sound.elapsed == 4 }
        sound.toggleMute()
        await wait { out.clips.count == 3 }
        precondition(out.clips.last?.elapsed == 4)
        sound.move(1)
        await wait { out.current == "a" }
        precondition(out.clips.last?.elapsed == 0 && sound.page == 1)
        out.now += 7.7
        await wait { out.fades == 1 }
        out.now += 0.4
        await wait { sound.page == 2 && out.current == "c" }
        out.unavailable.insert("b")
        sound.move(1)
        await wait { out.current == "a" }
        precondition(out.attempts.suffix(2) == ["b","a"])
        sound.move(-1)
        await wait { out.current == "c" }
        sound.close(active:true)
        sound.close(active:true)
        precondition(out.resumed == 1 && out.playing && out.current == nil)

        for event in ["interrupt","background","busy","seek","queue","expired","paused"] {
            let deck = TestOutput()
            let story = WrappedSound()
            if event == "paused" { deck.playing = false }
            if event == "expired" {
                deck.queue = WrappedQueue(ids:["a"],index:0,current:"a",second:23,sleepUntil:.distantPast)
            }
            story.open(summary:solo,ids:ids,output:deck)
            await wait { deck.current == "a" }
            switch event {
            case "interrupt": story.interrupt()
            case "busy": deck.busy = true
            case "seek": deck.queue = WrappedQueue(ids:["a","b"],index:0,current:"a",second:42,sleepUntil:nil)
            case "queue": deck.queue = WrappedQueue(ids:["a","c"],index:0,current:"a",second:23,sleepUntil:nil)
            default: break
            }
            story.close(active:event != "background")
            precondition(deck.resumed == 0 && deck.current == nil)
        }

        let slow = TestOutput()
        slow.delayed = true
        let navigating = WrappedSound { slow.now }
        navigating.open(summary:summary,ids:ids,output:slow)
        await wait { !slow.attempts.isEmpty }
        slow.delayed = false
        navigating.move(1)
        await wait { slow.current == "a" }
        precondition(slow.clips.count == 1 && slow.clips.first?.page == 1)
        slow.unavailable = ids
        navigating.move(1)
        await wait { navigating.credit == "Fragmento no disponible" }
        precondition(slow.current == nil)
        navigating.manual = true
        slow.now += 8
        await wait { navigating.paused }
        precondition(navigating.page == 2)
        slow.delayed = true
        slow.unavailable = []
        navigating.togglePause()
        await Task.yield()
        navigating.close(active:true)
        await Task.yield()
        precondition(slow.current == nil && slow.clips.count == 1 && slow.resumed == 1)

        let live = TestOutput()
        live.busy = true
        let quiet = WrappedSound()
        quiet.open(summary:summary,ids:ids,output:live)
        await Task.yield()
        precondition(quiet.muted && live.paused == 0 && live.attempts.isEmpty)
        quiet.close(active:true)
        precondition(live.resumed == 0)
        print("OK · Wrapped, selección por historia, silencios, fundido, cambios, pausas, interrupciones y retorno a la cola")
    }
}
