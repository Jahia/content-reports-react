import axios from 'axios';

/**
 * Sends a GraphQL request. An error in the answer is thrown.
 *
 * @param {string} graphqlEndpoint
 * @param {string} query
 * @param {object} variables
 * @returns {Promise<object>} the data of the answer
 */
export const postGraphql = async (graphqlEndpoint, query, variables = {}) => {
    const response = await axios.post(graphqlEndpoint, {query, variables}, {
        headers: {'Content-Type': 'application/json'},
        withCredentials: true
    });

    if (response.data?.errors?.length) {
        const message = response.data.errors.map(err => err.message).join('\n');
        throw new Error(message);
    }

    return response.data.data;
};

/**
 * Gives a text to the browser as a CSV file to save.
 *
 * @param {string} content
 * @param {string} fileName
 */
export const saveAsFile = (content, fileName) => {
    const url = URL.createObjectURL(new Blob([content], {type: 'text/csv;charset=utf-8'}));
    const link = document.createElement('a');
    link.href = url;
    link.download = fileName;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
};
