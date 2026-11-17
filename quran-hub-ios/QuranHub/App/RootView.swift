import SwiftUI

/// Top-level navigation. The reader is the home screen; everything else is one tap away.
struct RootView: View {
    @State private var selection: Destination = .read

    enum Destination: Hashable { case read, index, settings }

    var body: some View {
        TabView(selection: $selection) {
            ReaderView()
                .tabItem { Label("Read", systemImage: "book") }
                .tag(Destination.read)

            SurahIndexView()
                .tabItem { Label("Index", systemImage: "list.bullet") }
                .tag(Destination.index)

            SettingsView()
                .tabItem { Label("Settings", systemImage: "gearshape") }
                .tag(Destination.settings)
        }
    }
}

#Preview {
    RootView().environment(AppSettings())
}
