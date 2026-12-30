package com.arsudoku.app.ar

/**
 * Sudoku exact-cover solver using Knuth's Algorithm X + Dancing Links (DLX).
 */
class SudokuSolver {

    open class Data(
        var column: Column? = null,
        val guess: Guess? = null
    ) {
        var left: Data = this
        var right: Data = this
        var up: Data = this
        var down: Data = this

        fun insertRight(node: Data) {
            node.left = this
            node.right = this.right
            this.right.left = node
            this.right = node
        }

        fun insertDown(node: Data) {
            node.up = this
            node.down = this.down
            this.down.up = node
            this.down = node
        }
    }

    class Column : Data() {
        var size: Int = 0
    }

    class Guess(
        val x: Int,
        val y: Int,
        val entry: Int,
        var isKnown: Boolean = false
    )

    private val columnRoot = Column()
    private val columnLookup = ArrayList<Column>(81 * 4)
    private val rowLookup = arrayOfNulls<Data>(9 * 9 * 9)
    val solution = ArrayList<Data>(81)

    init {
        repeat(81 * 4) {
            val col = Column()
            columnRoot.insertRight(col)
            columnLookup.add(col)
        }

        for (x in 0 until 9) {
            for (y in 0 until 9) {
                for (entry in 0 until 9) {
                    val guess = Guess(x, y, entry + 1)

                    // 1. Cell constraint
                    val entryCol = columnLookup[y * 9 + x]
                    val entryNode = Data(entryCol, guess)
                    rowLookup[(y * 9 + x) * 9 + entry] = entryNode
                    entryCol.insertDown(entryNode)
                    entryCol.size++

                    // 2. Row constraint
                    val rowCol = columnLookup[81 + y * 9 + entry]
                    val rowNode = Data(rowCol, guess)
                    entryNode.insertRight(rowNode)
                    rowCol.insertDown(rowNode)
                    rowCol.size++

                    // 3. Column constraint
                    val colCol = columnLookup[81 * 2 + x * 9 + entry]
                    val colNode = Data(colCol, guess)
                    rowNode.insertRight(colNode)
                    colCol.insertDown(colNode)
                    colCol.size++

                    // 4. Box constraint
                    val boxX = x / 3
                    val boxY = y / 3
                    val boxCol = columnLookup[81 * 3 + (boxY * 3 + boxX) * 9 + entry]
                    val boxNode = Data(boxCol, guess)
                    colNode.insertRight(boxNode)
                    boxCol.insertDown(boxNode)
                    boxCol.size++
                }
            }
        }
    }

    /**
     * Marks a recognized clue (entry in 0..8) as known and covers its constraints.
     * Returns false if it conflicts with an already-set clue.
     */
    fun setNumber(x: Int, y: Int, entry: Int): Boolean {
        val row = rowLookup[(y * 9 + x) * 9 + entry] ?: return false
        val col = row.column ?: return false
        // Guard against duplicate conflicting clues from OCR
        if (col.right.left !== col || col.left.right !== col) {
            return false
        }
        row.guess?.isKnown = true
        solution.add(row)
        cover(col)
        var r = row.right
        while (r !== row) {
            r.column?.let { cover(it) }
            r = r.right
        }
        return true
    }

    private fun getSmallestColumn(): Column {
        var smallest = columnRoot.right as Column
        var col = smallest.right
        while (col !== columnRoot) {
            val c = col as Column
            if (c.size < smallest.size) {
                smallest = c
            }
            col = col.right
        }
        return smallest
    }

    fun search(depth: Int = 0): Boolean {
        if (depth > 100) return false
        if (columnRoot.right === columnRoot) return true

        val column = getSmallestColumn()
        if (column.size == 0) return false

        cover(column)
        var row = column.down
        while (row !== column) {
            solution.add(row)
            var r = row.right
            while (r !== row) {
                r.column?.let { cover(it) }
                r = r.right
            }
            if (search(depth + 1)) {
                return true
            }
            var l = row.left
            while (l !== row) {
                l.column?.let { uncover(it) }
                l = l.left
            }
            solution.removeAt(solution.lastIndex)
            row = row.down
        }
        uncover(column)
        return false
    }

    private fun cover(column: Column) {
        column.right.left = column.left
        column.left.right = column.right
        var row = column.down
        while (row !== column) {
            var r = row.right
            while (r !== row) {
                r.down.up = r.up
                r.up.down = r.down
                r.column?.let { it.size-- }
                r = r.right
            }
            row = row.down
        }
    }

    private fun uncover(column: Column) {
        var row = column.up
        while (row !== column) {
            var l = row.left
            while (l !== row) {
                l.down.up = l
                l.up.down = l
                l.column?.let { it.size++ }
                l = l.left
            }
            row = row.up
        }
        column.right.left = column
        column.left.right = column
    }
}
