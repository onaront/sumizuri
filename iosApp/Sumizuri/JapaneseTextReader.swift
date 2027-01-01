#if !targetEnvironment(simulator)
import MLKitTextRecognitionCommon
import MLKitTextRecognitionJapanese
import MLKitVision
import Shared
import UIKit

final class JapaneseTextReader: NSObject, JapaneseReader {
    private let lock = NSLock()
    private lazy var recognizer = TextRecognizer.textRecognizer(options: JapaneseTextRecognizerOptions())

    // Called synchronously by the page or selection worker, never on the UI thread.
    func recognize(image: Data) -> [RecognizedLine]? {
        guard !Thread.isMainThread, let source = UIImage(data: image), let pixels = source.cgImage else {
            return nil
        }
        lock.lock()
        defer { lock.unlock() }
        let input = VisionImage(image: source)
        input.orientation = source.imageOrientation
        guard let result = try? recognizer.results(in: input) else { return nil }
        return result.blocks.flatMap { block in
            block.lines.map { line in
                let rect = line.frame
                return RecognizedLine(
                    text: line.text,
                    left: Float(rect.minX), top: Float(rect.minY),
                    right: Float(rect.maxX), bottom: Float(rect.maxY),
                    width: Int32(pixels.width), height: Int32(pixels.height)
                )
            }
        }
    }
}
#endif
