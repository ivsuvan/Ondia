#if CARPLAY
import CarPlay
import UIKit
import Combine

@MainActor final class CarPlayScene: UIResponder, CPTemplateApplicationSceneDelegate {
    private var controller: CPInterfaceController?
    private var root: CPListTemplate?
    private let radio = Radio.shared
    private var change: AnyCancellable?

    func templateApplicationScene(_ templateApplicationScene: CPTemplateApplicationScene,
                                  didConnect interfaceController: CPInterfaceController) {
        controller = interfaceController
        let home = CPListTemplate(title:"Ondia",sections:sections())
        root = home
        interfaceController.setRootTemplate(home,animated:false,completion:nil)
        change = radio.$db.debounce(for:.milliseconds(500),scheduler:RunLoop.main).sink { [weak self] _ in
            guard let self else { return }
            self.root?.updateSections(self.sections())
        }
    }
    func templateApplicationScene(_ templateApplicationScene: CPTemplateApplicationScene,
                                  didDisconnectInterfaceController interfaceController: CPInterfaceController) {
        change = nil
        controller = nil
        root = nil
    }
    private func sections() -> [CPListSection] {
        var items: [CPListItem] = []
        if radio.current != nil {
            let item = CPListItem(text:"En el aire",detailText:radio.current?.title)
            item.handler = { [weak self] _, done in
                self?.controller?.pushTemplate(CPNowPlayingTemplate.shared,animated:true,completion:nil)
                done()
            }
            items.append(item)
        }
        func add(_ name: String,_ tracks: [Track],_ trip: Trip? = nil) {
            guard !tracks.isEmpty else { return }
            let item = CPListItem(text:name,detailText:"\(tracks.count) temas")
            item.handler = { [weak self] _, done in
                defer { done() }
                guard let self else { return }
                self.radio.play(tracks,trip:trip)
                self.controller?.pushTemplate(CPNowPlayingTemplate.shared,animated:true,completion:nil)
            }
            items.append(item)
        }
        let db = radio.db
        add("Favoritos",db.tracks.filter { db.favorites.contains($0.id) })
        for trip in db.trips { add(trip.name,radio.tracks(trip.ids),trip) }
        for list in db.shelves { add(list.name,radio.tracks(list.ids)) }
        add("Biblioteca",db.tracks)
        if items.isEmpty {
            let row = CPListItem(text:"Escuchar las maquetas",detailText:"Ondia")
            row.handler = { [weak self] _, done in
                self?.radio.demo()
                self?.controller?.pushTemplate(CPNowPlayingTemplate.shared,animated:true,completion:nil)
                done()
            }
            items.append(row)
        }
        return [CPListSection(items:Array(items.prefix(CPListTemplate.maximumItemCount)))]
    }
}
#endif
