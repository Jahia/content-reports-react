import React, {useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import {ACCESS_REVIEW_USER_QUERY, ACCESS_REVIEW_USERS_QUERY} from '../../../graphql/accessReviewQueries';
import ReviewResult from './ReviewResult';
import {useReviewView} from './useReviewView';
import {entryColumns, formatRole} from './formats';
import styles from './AccessReview.module.scss';

const SEARCH_ID = 'content-reports-access-review-search';
const NO_SEARCH = {users: null, error: null, isLoading: false};

const UserView = ({executeQuery}) => {
    const {t} = useTranslation('contentReportReact');
    const [text, setText] = useState('');
    const [search, setSearch] = useState(NO_SEARCH);
    const [userPath, setUserPath] = useState(null);
    const view = useReviewView({executeQuery, query: ACCESS_REVIEW_USER_QUERY, fileName: 'user-roles', filters: userPath && {userPath}});

    const handleSearch = async event => {
        event.preventDefault();
        setUserPath(null);
        setSearch({...NO_SEARCH, isLoading: true});
        try {
            const data = await executeQuery(ACCESS_REVIEW_USERS_QUERY, {search: text});
            setSearch({...NO_SEARCH, users: data?.admin?.contentReportsAccessReview?.users || []});
        } catch (error) {
            setSearch({...NO_SEARCH, error});
        }
    };

    return (
        <>
            <form className={styles.toolbar} role="search" onSubmit={handleSearch}>
                <div className={styles.field}>
                    <label htmlFor={SEARCH_ID}>{t('accessReview.user.search')}</label>
                    <span id={`${SEARCH_ID}-hint`} className={styles.hint}>{t('accessReview.user.hint')}</span>
                    <input
                        required
                        type="text"
                        id={SEARCH_ID}
                        className={styles.input}
                        autoComplete="off"
                        aria-describedby={`${SEARCH_ID}-hint`}
                        value={text}
                        onChange={event => setText(event.target.value)}
                    />
                </div>
                <button type="submit" className={styles.primaryButton}>{t('accessReview.user.find')}</button>
            </form>
            <p className={styles.status} role="status">
                {search.isLoading && t('accessReview.loading')}
                {search.users && (search.users.length > 0 ? t('accessReview.user.found', {number: search.users.length}) : t('accessReview.user.notFound'))}
            </p>
            {search.error && <div className={styles.error} role="alert">{search.error.message}</div>}
            {search.users?.length > 0 && (
                <ul className={styles.choices} aria-label={t('accessReview.user.choices')}>
                    {search.users.map(path => (
                        <li key={path}>
                            <button type="button" className={styles.choice} aria-pressed={path === userPath} onClick={() => setUserPath(path)}>{path}</button>
                        </li>
                    ))}
                </ul>
            )}
            {userPath && (
                <ReviewResult
                    view={view}
                    caption={t('accessReview.user.caption', {user: userPath})}
                    emptyText={t('accessReview.user.empty')}
                    columns={[
                        {key: 'role', label: t('accessReview.columns.role'), render: row => formatRole(row.role, t)},
                        ...entryColumns(t)
                    ]}
                />
            )}
        </>
    );
};

UserView.propTypes = {
    executeQuery: PropTypes.func.isRequired
};

export default UserView;
