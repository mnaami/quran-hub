import SwiftUI

/// Credits for the Quran text, fonts and recitations the app uses.
struct SourcesView: View {
    var body: some View {
        Form {
            Section {
                KFGQPCCredit()
            } header: {
                Text("Mushaf")
            }
            Section {
                ForEach(TafsirBook.all) { book in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: "تفسير \(book.name)")
                        Text(verbatim: book.author)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .environment(\.layoutDirection, .rightToLeft)
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text(verbatim: "نصوص تفسيري القرطبي والطبري من المكتبة القرآنية الشاملة (qul.tarteel.ai).")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .rightToLeft)
                    Text(verbatim: "Al-Qurtubi and At-Tabari text from the Quranic Universal Library (qul.tarteel.ai).")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .leftToRight)
                }
                .font(.footnote)
                .foregroundStyle(.secondary)
                VStack(alignment: .leading, spacing: 4) {
                    Text(verbatim: "إعراب الكلمات من «شجرة القرآن النحوية» (The Quranic Treebank، NoorBayan، رخصة MIT)، المبنية على «المدونة القرآنية» للدكتور قيس دوكس رحمه الله (corpus.quran.com).")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .rightToLeft)
                    Text(verbatim: "Word i'rab from The Quranic Treebank by NoorBayan (MIT licence), built on the Quranic Arabic Corpus by Dr. Kais Dukes (corpus.quran.com).")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .leftToRight)
                }
                .font(.footnote)
                .foregroundStyle(.secondary)
                Link(destination: URL(string: "https://quranpedia.net")!) {
                    Text("Tafsir text from Quranpedia (quranpedia.net), open data.")
                        .font(.footnote)
                }
            } header: {
                Text("Tafsir")
            }
            Section {
                VStack(alignment: .leading, spacing: 4) {
                    Text(verbatim: "التلاوات من موقع mp3quran.net وموقع everyayah.com، ولكل قارئ حقوق تلاوته.")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .rightToLeft)
                    Text(verbatim: "Recitations from mp3quran.net and everyayah.com; each recitation belongs to its reciter.")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .leftToRight)
                    Text(verbatim: "توقيت الآيات للقارئ أحمد كاسب من QUD Technologies - Qur'anic Universal Audio (https://qud.dev)، وتلاوته من موقع way2quran.com. الرخصة: https://github.com/QUD-Technologies/quranic-universal-audio/blob/main/LICENSE")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .rightToLeft)
                    Text(verbatim: "Ayah timings for Ahmed Kaseb: QUD Technologies - Qur'anic Universal Audio (https://qud.dev). His recitation is from way2quran.com. Licence: https://github.com/QUD-Technologies/quranic-universal-audio/blob/main/LICENSE")
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .leftToRight)
                }
                .font(.footnote)
                .foregroundStyle(.secondary)
            } header: {
                Text("Recitations")
            }
        }
        .navigationTitle("Sources")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// The attribution KFGQPC asked for, always in both Arabic and English, whatever the app language.
struct KFGQPCCredit: View {
    static let arabic = "خط ونص روايتي حفص عن عاصم وورش عن نافع من مجمع الملك فهد لطباعة المصحف الشريف بالمدينة المنورة، يُستخدم بإذنه ودون أي تعديل."
    static let english = "Ḥafṣ ʿan ʿĀṣim and Warsh ʿan Nāfiʿ fonts and text by the King Fahd Complex for the Printing of the Holy Quran, Madinah. Used with permission, unmodified."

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
