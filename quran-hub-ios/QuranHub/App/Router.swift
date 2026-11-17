import Observation

/// App-wide navigation state shared by the tabs.
@Observable
final class Router {
    enum Tab: Hashable { case read, index, settings }

    /// A request for the reader to jump to a page. `id` makes repeated
    /// requests for the same page distinct.
    struct PageRequest: Equatable {
        let page: Int
        let id: Int
    }

    var tab: Tab = .read
    private(set) var pageRequest: PageRequest?
    private var nextID = 0

    /// Switch to the reader and show `page`.
    func open(page: Int) {
        nextID += 1
        pageRequest = PageRequest(page: page, id: nextID)
        tab = .read
    }
}
