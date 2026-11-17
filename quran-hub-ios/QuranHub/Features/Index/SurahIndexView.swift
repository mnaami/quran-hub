import SwiftUI

/// Surah / juz index. Placeholder until the metadata pack (surah names,
/// start pages per riwayah) is available.
struct SurahIndexView: View {
    var body: some View {
        NavigationStack {
            ContentUnavailableView(
                "Index coming soon",
                systemImage: "list.bullet",
                description: Text("Surahs, juz and hizb will appear here once the Quran data is installed.")
            )
            .navigationTitle("Index")
        }
    }
}

#Preview {
    SurahIndexView()
}
