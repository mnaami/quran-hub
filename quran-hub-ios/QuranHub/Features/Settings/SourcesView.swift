import SwiftUI

/// Credits for the Quran text, fonts and recitations the app uses.
struct SourcesView: View {
    var body: some View {
        Form {
            Section {
                KFGQPCCredit()
            } header: {
                Text("Warsh mushaf")
            }
        }
        .navigationTitle("Sources")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// The attribution KFGQPC asked for, always in both Arabic and English, whatever the app language.
struct KFGQPCCredit: View {
    static let arabic = "خط ونص رواية ورش عن نافع من مجمع الملك فهد لطباعة المصحف الشريف بالمدينة المنورة، يُستخدم بإذنه ودون أي تعديل."
    static let english = "Warsh ʿan Nāfiʿ font and text by the King Fahd Complex for the Printing of the Holy Quran, Madinah. Used with permission, unmodified."

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(verbatim: Self.arabic)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, .rightToLeft)
            Text(verbatim: Self.english)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, .leftToRight)
        }
        .font(.footnote)
        .foregroundStyle(.secondary)
    }
}

#Preview {
    NavigationStack { SourcesView() }
}
