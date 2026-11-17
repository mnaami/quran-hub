import Observation

/// App-wide navigation state shared by the tabs.
@Observable
final class Router {
    enum Tab: Hashable { case read, index, bookmarks, settings }

    /// A request for the reader to jump to a page. `id` makes repeated
    /// requests for the same page distinct.
    struct PageRequest: Equatable {
        let page: Int
        /// Ayah to highlight briefly after the jump.
        let highlight: AyahRef?
        let id: Int
    }

    var tab: Tab = .read
    /// The search sheet is shown (from the index or the reader chrome).
    var showsSearch = false
    private(set) var pageRequest: PageRequest?
    private var nextID = 0

    /// Switch to the reader and show `page`, optionally flashing `highlight`.
    func open(page: Int, highlight: AyahRef? = nil) {
        nextID += 1
        pageRequest = PageRequest(page: page, highlight: highlight, id: nextID)
        tab = .read
    }
}
