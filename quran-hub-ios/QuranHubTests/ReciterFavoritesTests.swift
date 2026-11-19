import XCTest
@testable import QuranHub

final class ReciterFavoritesTests: XCTestCase {
    func testToggleAddsThenRemoves() {
        var stored = ""
        stored = Recitation.toggleFavorite("husary", in: stored)
        stored = Recitation.toggleFavorite("minshawi", in: stored)
        XCTAssertEqual(Recitation.favoriteIDs(stored), ["husary", "minshawi"])
        stored = Recitation.toggleFavorite("husary", in: stored)
        XCTAssertEqual(Recitation.favoriteIDs(stored), ["minshawi"])
        XCTAssertEqual(Recitation.favoriteIDs(Recitation.toggleFavorite("minshawi", in: stored)), [])
    }

    func testFavoritesComeFirstInBundledOrder() {
        let ids = ["a", "b", "c", "d", "e"]
        XCTAssertEqual(Recitation.favoritesFirst(ids, id: { $0 }, favorites: ["d", "b"]), ["b", "d", "a", "c", "e"])
        XCTAssertEqual(Recitation.favoritesFirst(ids, id: { $0 }, favorites: []), ids)
        // A favourite of the other riwayah is not in this list and changes nothing.
        XCTAssertEqual(Recitation.favoritesFirst(ids, id: { $0 }, favorites: ["warsh_x"]), ids)
    }
}
